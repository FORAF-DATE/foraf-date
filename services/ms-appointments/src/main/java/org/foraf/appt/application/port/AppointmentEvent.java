package org.foraf.appt.application.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;

/** What other services learn about an appointment: identifiers only, without personal or clinical data. */
public record AppointmentEvent(UUID eventId, String type, Instant occurredAt, UUID appointmentId, UUID patientId,
                               UUID specialistId, UUID serviceId) {

    /** Empty when the change is of no interest outside, such as a hold that is released. */
    public static Optional<AppointmentEvent> between(Appointment before, Appointment after) {
        String type = null;
        if (before.status() == AppointmentStatus.HELD && after.status() == AppointmentStatus.CONFIRMED) {
            type = "AppointmentConfirmed";
        } else if (before.status() == AppointmentStatus.CONFIRMED
                || before.status() == AppointmentStatus.NOT_ATTENDED) {
            if (after.status() == AppointmentStatus.CANCELLED) {
                type = "AppointmentCancelled";
            } else if (!before.slot().equals(after.slot()) || !before.specialistId().equals(after.specialistId())) {
                type = "AppointmentRescheduled";
            } else if (after.status() == AppointmentStatus.NO_SHOW) {
                type = "AppointmentNoShow";
            }
        } else if (after.status() == AppointmentStatus.NOT_ATTENDED) {
            type = "AppointmentNotAttended";
        }
        return Optional.ofNullable(type).map(found -> new AppointmentEvent(UUID.randomUUID(), found, Instant.now(),
                after.id(), after.patientId(), after.specialistId(), after.serviceId()));
    }
}
