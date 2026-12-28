package org.foraf.appt.application.query;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.NotFoundException;
import org.foraf.appt.application.port.ServiceCatalog;
import org.foraf.appt.application.port.SlotProvider;
import org.foraf.appt.application.port.SlotUnavailableException;
import org.foraf.appt.application.port.Specialist;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.AppointmentRules;
import org.foraf.appt.domain.RuleViolationException;
import org.foraf.appt.domain.TimeSlot;
import org.springframework.stereotype.Service;

@Service
public class AvailabilityQueryHandler {

    private final ServiceCatalog catalog;
    private final SlotProvider slots;
    private final AppointmentRepository appointments;
    private final Clock clock;
    private final ZoneId zone;

    public AvailabilityQueryHandler(ServiceCatalog catalog, SlotProvider slots, AppointmentRepository appointments,
                                    Clock clock) {
        this.catalog = catalog;
        this.slots = slots;
        this.appointments = appointments;
        this.clock = clock;
        this.zone = clock.getZone();
    }

    public List<Specialist> specialists(UUID serviceId) {
        return catalog.specialistsFor(serviceId);
    }

    /**
     * Free slots the caller is allowed to book.
     *
     * @param patientId whose own appointments are left out too; null when staff have not chosen a patient
     * @param movedId   the appointment being moved, which does not count against its patient
     */
    public List<TimeSlot> freeSlots(UUID specialistId, UUID serviceId, LocalDate from, LocalDate to, ActorType actor,
                                    UUID patientId, UUID movedId) {
        requireCompatible(specialistId, serviceId);
        Instant now = clock.instant();
        AppointmentRules rules = appointments.rules();
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
        List<TimeSlot> taken = new ArrayList<>(appointments.takenSlots(specialistId, start, end, now));
        if (patientId != null) {
            taken.addAll(appointments.patientTakenSlots(patientId, movedId, start, end, now));
        }
        return slots.workingSlots(specialistId, serviceId, from, to).stream()
                .filter(slot -> bookable(rules, slot, actor, now))
                .filter(slot -> taken.stream().noneMatch(busy ->
                        busy.start().isBefore(slot.end()) && slot.start().isBefore(busy.end())))
                .toList();
    }

    /** The working slot that starts at that moment, for a specialist who attends the service. */
    public TimeSlot offeredSlot(UUID specialistId, UUID serviceId, Instant startAt) {
        requireCompatible(specialistId, serviceId);
        LocalDate day = LocalDate.ofInstant(startAt, zone);
        return slots.workingSlots(specialistId, serviceId, day, day).stream()
                .filter(working -> working.start().equals(startAt))
                .findFirst()
                .orElseThrow(() -> new SlotUnavailableException(SlotUnavailableException.Code.NOT_OFFERED,
                        "The specialist does not offer this time"));
    }

    private void requireCompatible(UUID specialistId, UUID serviceId) {
        if (catalog.specialistsFor(serviceId).stream().noneMatch(found -> found.id().equals(specialistId))) {
            throw new NotFoundException("The specialist does not attend this service");
        }
    }

    private static boolean bookable(AppointmentRules rules, TimeSlot slot, ActorType actor, Instant now) {
        try {
            rules.requireBookable(slot, actor, now);
            return true;
        } catch (RuleViolationException notBookable) {
            return false;
        }
    }
}
