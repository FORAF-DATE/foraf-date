package org.foraf.srvc.domain.port.in;

import java.math.BigDecimal;
import java.util.UUID;

/** Input to create a service; {@code actor} identifies who performs the change in the audit log. */
public record CreateServiceCommand(
        UUID specialtyId,
        String code,
        String name,
        String description,
        int durationMinutes,
        BigDecimal price,
        boolean requiresPreparation,
        String actor) {
}
