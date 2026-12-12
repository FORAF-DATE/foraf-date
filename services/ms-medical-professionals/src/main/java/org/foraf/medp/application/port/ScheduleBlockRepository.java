package org.foraf.medp.application.port;

import java.util.Optional;
import java.util.UUID;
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
}
