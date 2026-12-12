package org.foraf.srvc.infrastructure.adapter.in.rest;

import jakarta.validation.constraints.NotNull;

public record ChangeServiceStatusRequest(@NotNull Boolean active) {
}
