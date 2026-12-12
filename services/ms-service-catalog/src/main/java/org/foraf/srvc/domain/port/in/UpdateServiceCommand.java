package org.foraf.srvc.domain.port.in;

import java.util.Set;
import java.util.UUID;

/** Input to replace the editable details of a service; a null {@code compatibleSpecialtyIds} keeps the current ones. */
public record UpdateServiceCommand(
        UUID serviceId,
        UUID specialtyId,
        Set<UUID> compatibleSpecialtyIds,
        String code,
        String name,
        String description,
        int durationMinutes,
        boolean requiresPreparation,
        String actor) {
}
