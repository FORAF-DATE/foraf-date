package org.foraf.medp.application.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.medp.domain.BlockStatus;
import org.foraf.medp.domain.ScheduleBlock;

public interface ScheduleBlockRepository {

    /**
     * Persists a new active block.
     *
     * @throws org.foraf.medp.domain.OverlappingBlockException if it overlaps another active block of the specialist
     */
    void create(ScheduleBlock block);

    /** Persists the status and release date of an existing block. */
    void update(ScheduleBlock block);

    Optional<ScheduleBlock> findById(UUID id);

    /** The specialist's blocks ordered by start date; a {@code null} status returns active and released ones. */
    List<ScheduleBlock> findBySpecialist(UUID specialistId, BlockStatus status);

    /** The specialist's {@code ACTIVE} blocks that overlap {@code [from, to)}. */
    List<ScheduleBlock> findActiveOverlapping(UUID specialistId, Instant from, Instant to);
}
