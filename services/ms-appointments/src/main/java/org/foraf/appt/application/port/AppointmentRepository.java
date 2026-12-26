package org.foraf.appt.application.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentRules;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.TimeSlot;

public interface AppointmentRepository {

    AppointmentRules rules();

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

    /** Stores a change of status, only if the appointment still has the previous one. */
    void updateStatus(Appointment changed, AppointmentStatus previous, UUID actorId);

    void expireStaleHolds(Instant now);
}
