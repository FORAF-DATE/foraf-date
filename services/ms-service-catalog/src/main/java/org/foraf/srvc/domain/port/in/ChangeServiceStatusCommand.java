package org.foraf.srvc.domain.port.in;

import java.util.UUID;

/** Input to activate or deactivate a service. */
public record ChangeServiceStatusCommand(UUID serviceId, boolean active, String actor) {
}
