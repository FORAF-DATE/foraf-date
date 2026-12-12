package org.foraf.srvc.domain.port.in;

import java.math.BigDecimal;
import java.util.UUID;

/** Input to replace the editable details of a service. */
public record UpdateServiceCommand(
        UUID serviceId,
        UUID specialtyId,
        String code,
        String name,
        String description,
        int durationMinutes,
        BigDecimal price,
        boolean requiresPreparation,
        String actor) {
}
