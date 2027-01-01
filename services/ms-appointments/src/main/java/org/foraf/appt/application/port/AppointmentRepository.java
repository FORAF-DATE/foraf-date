package org.foraf.appt.application.port;

import java.time.Instant;
import java.time.LocalTime;
import java.util.Map;
import java.util.Collection;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.appt.domain.ClinicCancellation;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentRules;
import org.foraf.appt.domain.PaymentStatus;
import org.foraf.appt.domain.TimeSlot;

public interface AppointmentRepository {

    AppointmentRules rules();

    /** When the clinic closes. */
    LocalTime closingTime();

    void saveClosingTime(LocalTime closes);

    Optional<Appointment> findById(UUID id);

    Optional<Appointment> findByIdempotencyKey(UUID createdBy, String key);

    /** Times a specialist is taken between two moments, leaving out holds that already ran out. */
    List<TimeSlot> takenSlots(UUID specialistId, Instant from, Instant to, Instant now);

    /**
     * Expires the stale holds and stores the new one, in one transaction.
     *
     * @throws SlotUnavailableException when the slot or the patient is already taken
     */
    void insertHold(Appointment hold, UUID createdBy, String idempotencyKey, Instant now);

    Optional<Appointment> findByCheckInToken(UUID token);

    /** Confirmed appointments that started before a moment, flagged or not. */
    List<Appointment> findAwaitingCheckIn(Instant startedBefore);

    /** Checked-in appointments that started before a moment and were never seen. */
    List<Appointment> findStillWaiting(Instant startedBefore);

    /** Appointments in consultation that started before a moment. */
    List<Appointment> findStillInConsultation(Instant startedBefore);

    /** Times a patient is taken between two moments, leaving out the appointment being moved, if any. */
    List<TimeSlot> patientTakenSlots(UUID patientId, UUID movedId, Instant from, Instant to, Instant now);

    void saveRules(AppointmentRules rules, UUID updatedBy);

    /** Confirmed appointments waiting to be rescheduled, by time. */
    List<Appointment> findFlagged();

    /** Flagged or not attended: waiting for someone to choose another time. */
    List<Appointment> findAwaitingNewTime();

    /** Why the clinic cancelled those of these appointments that it cancelled by itself. */
    Map<UUID, ClinicCancellation> findClinicCancellations(Collection<UUID> appointmentIds);

    /** Held and confirmed appointments of a specialist that overlap a period. */
    List<Appointment> findUpcoming(UUID specialistId, Instant from, Instant to);

    /** Held and confirmed appointments for a service that have not ended yet. */
    List<Appointment> findUpcomingForService(UUID serviceId, Instant from);

    /** @return false when the event had already been applied */
    boolean registerEvent(UUID eventId);

    /** Appointments confirmed at some point that start between two moments, by time. */
    List<Appointment> findConfirmedStarting(Instant from, Instant to);

    /** The patient's slots whose hold has not run out, soonest first. */
    List<Appointment> findLiveHoldsByPatient(UUID patientId, Instant now);

    /** Appointments the patient confirmed at some point, newest first. */
    List<Appointment> findConfirmedByPatient(UUID patientId);

    /**
     * Stores a change and its history, only if the appointment is still as it was read.
     *
     * @throws SlotUnavailableException when the new time is taken or the appointment changed in the meantime
     */
    void update(Appointment before, Appointment after, UUID actorId, String reason);

    void expireStaleHolds(Instant now);

    Optional<PaymentStatus> findPaymentStatus(UUID appointmentId);

    Map<UUID, PaymentStatus> findPaymentStatuses(Collection<UUID> appointmentIds);

    /** When the slot of a hold may stop being extended: {@code total} after it was first held. */
    Instant holdLimit(UUID appointmentId, Duration total);

    void extendHold(UUID appointmentId, Instant expiresAt);

    /** Queues an event for other services, in the current transaction. */
    void publish(AppointmentEvent event);

    void updatePaymentStatus(UUID appointmentId, PaymentStatus status);
}
