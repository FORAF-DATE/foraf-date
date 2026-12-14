package org.foraf.medp.application.usecase;

import org.foraf.medp.application.port.AgendaUpdateNotifier;
import org.foraf.medp.domain.AgendaUpdate;
import org.foraf.medp.domain.AgendaUpdateType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.SpecialistEventPublisher;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.SpecialtyRepository;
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
    private final SpecialtyRepository specialties;
    private final AvailabilityCache availabilityCache;
    private final SpecialistEventPublisher eventPublisher;

    private final AgendaUpdateNotifier agendaNotifier;
    private final TransactionOperations transaction;

    public SpecialistCommandHandler(SpecialistRepository specialists, SpecialtyRepository specialties,
                                    AvailabilityCache availabilityCache, SpecialistEventPublisher eventPublisher,
                                    AgendaUpdateNotifier agendaNotifier, TransactionOperations transaction) {
        this.specialists = specialists;
        this.specialties = specialties;
        this.availabilityCache = availabilityCache;
        this.eventPublisher = eventPublisher;
        this.agendaNotifier = agendaNotifier;
        this.transaction = transaction;
    }

    public Specialist register(RegisterSpecialistCommand command) {
        Specialist specialist = Specialist.register(command.caller().resolveProfileOwner(command.authUserId()),
                command.fullName(),
                command.professionalLicenseNumber(), command.contactEmail(),
                resolveSpecialties(command.specialtyIds()), Instant.now());
        transaction.executeWithoutResult(status -> {
            specialists.create(specialist);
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
                command.contactEmail(), resolveSpecialties(command.specialtyIds()), Instant.now());
        Set<UUID> currentSpecialtyIds = specialtyIds(updated);
        boolean specialtiesChanged = !specialtyIds(current).equals(currentSpecialtyIds);
        transaction.executeWithoutResult(status -> {
            specialists.update(updated);
            if (specialtiesChanged) {
                eventPublisher.publishSpecialtiesChanged(new SpecialistSpecialtiesChangedEvent(updated.id(),
                        currentSpecialtyIds, updated.updatedAt()));
            }
        });
        if (specialtiesChanged) {
            availabilityCache.evictSpecialist(updated.id());
        }
        notifyClients(AgendaUpdateType.SPECIALIST_UPDATED, updated.id());
        return updated;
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

    private void notifyClients(AgendaUpdateType type, UUID specialistId) {
        agendaNotifier.notifyUpdate(new AgendaUpdate(type, specialistId, Instant.now()));
    }

    private static Set<UUID> specialtyIds(Specialist specialist) {
        return specialist.specialties().stream().map(Specialty::id).collect(Collectors.toSet());
    }

    private Specialist find(UUID specialistId) {
        return specialists.findById(specialistId).orElseThrow(() -> new SpecialistNotFoundException(specialistId));
    }

    /** Every requested specialty must exist and be active. */
    private List<Specialty> resolveSpecialties(Set<UUID> specialtyIds) {
        if (specialtyIds == null || specialtyIds.isEmpty()) {
            return List.of();
        }
        List<Specialty> found = specialties.findByIds(specialtyIds).stream().filter(Specialty::active).toList();
        Collection<UUID> missing = specialtyIds.stream()
                .filter(id -> found.stream().noneMatch(specialty -> specialty.id().equals(id)))
                .toList();
        if (!missing.isEmpty()) {
            throw new SpecialtyNotFoundException(missing);
        }
        return found;
    }
}
