package org.foraf.medp.application.usecase;

import org.foraf.medp.application.port.AgendaUpdateNotifier;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.domain.WeeklySchedule;
import org.foraf.medp.domain.AgendaUpdate;
import org.foraf.medp.domain.AgendaUpdateType;
import org.foraf.medp.domain.InvalidSpecialistException;
import org.foraf.medp.domain.OfferedService;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.ClinicHoursRepository;
import org.foraf.medp.application.port.ScheduleEventPublisher;
import org.foraf.medp.application.port.SpecialistEventPublisher;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.SpecialistSpecialtiesChangedEvent;
import org.foraf.medp.domain.SpecialistStatusChangedEvent;
import org.foraf.medp.domain.Specialty;
import org.foraf.medp.domain.SpecialtyNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Command side: registers specialists, updates their profile, and changes their status. Administrators manage any
 * profile; an ophthalmologist registers and edits only their own. A profile update that
 * changes the set of specialties publishes a specialties event to other services. Every registration, update and
 * status change is also announced to the clients that are showing specialists.
 */
@Service
public class SpecialistCommandHandler {

    private final SpecialistRepository specialists;
    private final SpecialtyQueryHandler specialties;
    private final AvailabilityCache availabilityCache;
    private final SpecialistEventPublisher eventPublisher;

    private final AgendaUpdateNotifier agendaNotifier;
    private final TransactionOperations transaction;
    private final SpecialtyServiceQueryHandler offeredServices;
    private final WeeklyScheduleRepository schedules;
    private final ClinicHoursRepository clinicHours;
    private final ScheduleEventPublisher appointments;

    public SpecialistCommandHandler(SpecialistRepository specialists, SpecialtyQueryHandler specialties,
                                    AvailabilityCache availabilityCache, SpecialistEventPublisher eventPublisher,
                                    AgendaUpdateNotifier agendaNotifier, TransactionOperations transaction,
                                    SpecialtyServiceQueryHandler offeredServices,
                                    WeeklyScheduleRepository schedules, ScheduleEventPublisher appointments,
                                    ClinicHoursRepository clinicHours) {
        this.specialists = specialists;
        this.specialties = specialties;
        this.availabilityCache = availabilityCache;
        this.eventPublisher = eventPublisher;
        this.agendaNotifier = agendaNotifier;
        this.transaction = transaction;
        this.offeredServices = offeredServices;
        this.schedules = schedules;
        this.clinicHours = clinicHours;
        this.appointments = appointments;
    }

    public Specialist register(RegisterSpecialistCommand command) {
        Specialist profile = Specialist.register(command.caller().resolveProfileOwner(command.authUserId()),
                command.fullName(),
                command.professionalLicenseNumber(), command.contactEmail(),
                resolveSpecialties(command.specialtyIds(), command.bearerToken()), Instant.now());
        Specialist specialist = profile.withServices(resolveServices(command.serviceIds(), Set.of(),
                specialtyIds(profile), true, command.bearerToken()));
        transaction.executeWithoutResult(status -> {
            specialists.create(specialist);
            schedules.replace(WeeklySchedule.fullWeek(specialist.id(), clinicHours.current()));
            // A new specialist changes who can perform the services of those specialties.
            eventPublisher.publishSpecialtiesChanged(new SpecialistSpecialtiesChangedEvent(specialist.id(),
                    specialtyIds(specialist), specialist.createdAt()));
        });
        notifyClients(AgendaUpdateType.SPECIALIST_REGISTERED, specialist.id());
        return specialist;
    }

    public Specialist update(UpdateSpecialistCommand command) {
        Specialist current = find(command.specialistId());
        command.caller().requireProfileAccess(current);
        Specialist updated = current.withProfile(command.fullName(), command.professionalLicenseNumber(),
                command.contactEmail(), resolveSpecialties(command.specialtyIds(), command.bearerToken()),
                Instant.now());
        Set<UUID> currentSpecialtyIds = specialtyIds(updated);
        boolean specialtiesChanged = !specialtyIds(current).equals(currentSpecialtyIds);
        Specialist saved = updated.withServices(resolveServices(command.serviceIds(), current.serviceIds(),
                currentSpecialtyIds, specialtiesChanged, command.bearerToken()));
        // Both the specialties and the selected services decide which services the specialist is compatible with.
        boolean compatibilityChanged = specialtiesChanged || !current.serviceIds().equals(saved.serviceIds());
        Set<UUID> performed = compatibilityChanged ? performedServices(saved, command.bearerToken()) : Set.of();
        transaction.executeWithoutResult(status -> {
            specialists.update(saved);
            if (compatibilityChanged) {
                appointments.publishServicesChanged(saved.id(), performed);
                eventPublisher.publishSpecialtiesChanged(new SpecialistSpecialtiesChangedEvent(saved.id(),
                        currentSpecialtyIds, saved.updatedAt()));
            }
        });
        if (compatibilityChanged) {
            availabilityCache.evictSpecialist(saved.id());
        }
        notifyClients(AgendaUpdateType.SPECIALIST_UPDATED, saved.id());
        return saved;
    }

    /**
     * Changes the status, storing the status event with the change. Once committed, the specialist's availability
     * cache is evicted. Repeating the current status is a no-op without side effects.
     */
    public Specialist changeStatus(ChangeSpecialistStatusCommand command) {
        Specialist current = find(command.specialistId());
        if (current.status() == command.status()) {
            return current;
        }
        Instant now = Instant.now();
        Specialist updated = current.withStatus(command.status(), now);
        transaction.executeWithoutResult(status -> {
            specialists.update(updated);
            eventPublisher.publishStatusChanged(
                    new SpecialistStatusChangedEvent(updated.id(), updated.status(), now));
        });
        availabilityCache.evictSpecialist(updated.id());
        notifyClients(AgendaUpdateType.SPECIALIST_STATUS_CHANGED, updated.id());
        return updated;
    }

    /**
     * The selection to store. Without a requested one the current selection is kept, minus the services the new
     * specialties no longer cover. The catalog is only asked when the selection or the specialties change.
     */
    /** An empty selection means every service of the specialties. */
    private Set<UUID> performedServices(Specialist specialist, String bearerToken) {
        if (!specialist.serviceIds().isEmpty()) {
            return specialist.serviceIds();
        }
        return offeredServices.find(specialtyIds(specialist), bearerToken).stream()
                .map(OfferedService::id)
                .collect(Collectors.toSet());
    }

    private Set<UUID> resolveServices(Set<UUID> requested, Set<UUID> current, Set<UUID> specialtyIds,
                                      boolean specialtiesChanged, String bearerToken) {
        Set<UUID> wanted = requested == null ? current : requested;
        if (wanted.isEmpty() || (!specialtiesChanged && wanted.equals(current))) {
            return wanted;
        }
        Set<UUID> offered = offeredServices.find(specialtyIds, bearerToken).stream()
                .map(OfferedService::id)
                .collect(Collectors.toSet());
        if (requested == null) {
            return wanted.stream().filter(offered::contains).collect(Collectors.toSet());
        }
        if (!offered.containsAll(wanted)) {
            throw new InvalidSpecialistException(
                    "Every selected service must be an active service of the selected specialties");
        }
        return wanted;
    }

    private void notifyClients(AgendaUpdateType type, UUID specialistId) {
        agendaNotifier.notifyUpdate(new AgendaUpdate(type, specialistId, Instant.now()));
    }

    private static Set<UUID> specialtyIds(Specialist specialist) {
        return Set.copyOf(specialist.specialtyIds());
    }

    private Specialist find(UUID specialistId) {
        return specialists.findById(specialistId).orElseThrow(() -> new SpecialistNotFoundException(specialistId));
    }

    /** Every requested specialty must exist in the catalog and be active. */
    private List<UUID> resolveSpecialties(Set<UUID> specialtyIds, String bearerToken) {
        if (specialtyIds == null || specialtyIds.isEmpty()) {
            return List.of();
        }
        Set<UUID> active = specialties.find(specialtyIds, bearerToken).stream()
                .filter(Specialty::active)
                .map(Specialty::id)
                .collect(Collectors.toSet());
        Collection<UUID> missing = specialtyIds.stream().filter(id -> !active.contains(id)).toList();
        if (!missing.isEmpty()) {
            throw new SpecialtyNotFoundException(missing);
        }
        return specialtyIds.stream().sorted().toList();
    }
}
