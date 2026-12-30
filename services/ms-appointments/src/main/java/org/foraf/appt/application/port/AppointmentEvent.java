package org.foraf.appt.application.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;

/**
 * What other services learn about an appointment: identifiers and its time, without personal or clinical data.
 *
 * @param cause only on a cancellation: why it was cancelled
 */
public record AppointmentEvent(UUID eventId, String type, Instant occurredAt, UUID appointmentId, UUID patientId,
                               UUID specialistId, UUID serviceId, Instant startAt, CancellationCause cause) {

    public enum CancellationCause { PATIENT, CLINIC, NOT_RESCHEDULED }

    /** Empty when the change is of no interest outside, such as a hold that is released. */
    public static Optional<AppointmentEvent> between(Appointment before, Appointment after, UUID actorId) {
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
        } else if (before.status() == AppointmentStatus.CHECKED_IN && after.status() == AppointmentStatus.NO_SHOW) {
            type = "AppointmentNoShow";
        } else if (after.status() == AppointmentStatus.NOT_ATTENDED) {
            type = "AppointmentNotAttended";
        }
        // Whoever asks, giving up an appointment the clinic did not attend is on the clinic's account.
        CancellationCause cause = !"AppointmentCancelled".equals(type) ? null
                : before.status() == AppointmentStatus.NOT_ATTENDED ? CancellationCause.CLINIC
                : causeOf(after, actorId);
        return Optional.ofNullable(type).map(found -> of(found, after, cause));
    }

    /** A payment arrived for a slot that was no longer held: MS-Payments has to give the money back. */
    public static AppointmentEvent paymentNotApplied(Appointment appointment) {
        return of("AppointmentPaymentNotApplied", appointment, null);
    }

    /** Without an actor, the system cancelled what nobody rescheduled in time. */
    private static CancellationCause causeOf(Appointment appointment, UUID actorId) {
        if (actorId == null) {
            return CancellationCause.NOT_RESCHEDULED;
        }
        return actorId.equals(appointment.patientId()) ? CancellationCause.PATIENT : CancellationCause.CLINIC;
    }

    private static AppointmentEvent of(String type, Appointment appointment, CancellationCause cause) {
        return new AppointmentEvent(UUID.randomUUID(), type, Instant.now(), appointment.id(), appointment.patientId(),
                appointment.specialistId(), appointment.serviceId(), appointment.slot().start(), cause);
    }
}
