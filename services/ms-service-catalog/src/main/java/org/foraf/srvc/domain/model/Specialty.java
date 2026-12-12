package org.foraf.srvc.domain.model;

import java.util.UUID;

/** Ophthalmic specialty master data owned by MS-Service-Catalog. */
public record Specialty(UUID id, String code, String name, String description, boolean active) {
}
