package org.foraf.srvc.domain.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.srvc.domain.model.OphthalmicService;

public interface ServiceRepository {

    void updateStatus(UUID id, boolean active, Instant updatedAt);

    Optional<OphthalmicService> findById(UUID id);

    /** Lists services by name; inactive ones only when {@code includeInactive} is true. */
    List<OphthalmicService> findAll(boolean includeInactive);

    /** True when another service (other than {@code excludedId}, which may be null) already has the code. */}
