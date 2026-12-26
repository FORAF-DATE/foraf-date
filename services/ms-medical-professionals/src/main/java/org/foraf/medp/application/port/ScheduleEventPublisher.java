package org.foraf.medp.application.port;

import java.time.Instant;
import java.util.UUID;
import org.foraf.medp.domain.ScheduleBlock;

/** Announces the changes to when specialists can be booked. */
public interface ScheduleEventPublisher {

    /** Must be called in the transaction that creates the block. */
    void publishScheduleBlocked(ScheduleBlock block);

    /** Must be called in the transaction that deactivates the specialist. */
    void publishSpecialistDeactivated(UUID specialistId, Instant deactivatedAt);

    /** Free times may have appeared or changed. Must be called in the transaction that changes them. */
    void publishAvailabilityChanged(UUID specialistId);
}
