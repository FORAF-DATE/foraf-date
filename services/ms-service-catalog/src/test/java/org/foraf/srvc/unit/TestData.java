package org.foraf.srvc.unit;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.SpecialistSummary;
import org.foraf.srvc.domain.model.Specialty;

/** Builders for valid catalog objects, so each test states only what it changes. */
final class TestData {

    static final UUID RETINA = UUID.fromString("3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02");
    static final UUID GLAUCOMA = UUID.fromString("3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e03");
    static final UUID CORNEA = UUID.fromString("3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e04");
    static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private TestData() {
    }

    static OphthalmicService service() {
        return service(RETINA, Set.of(GLAUCOMA), true);
    }

    static OphthalmicService service(UUID specialtyId, Set<UUID> compatible, boolean active) {
        return new OphthalmicService(UUID.randomUUID(), specialtyId, compatible, "OCT-RETINA", "OCT Retina", "Scan",
                30, new BigDecimal("45.50"), true, active, "admin-1", NOW, NOW);
    }

    static OphthalmicService create(UUID specialtyId, Set<UUID> compatible, String code, String name, int duration,
                                    BigDecimal price) {
        return built(specialtyId, compatible, code, name, "d", duration, price, false, "admin-1");
    }

    static OphthalmicService built(UUID specialtyId, Set<UUID> compatible, String code, String name, String description,
                                   int duration, BigDecimal price, boolean requiresPreparation, String createdBy) {
        return new OphthalmicService(UUID.randomUUID(), specialtyId, compatible, code, name, description, duration, price,
                requiresPreparation, true, createdBy, NOW, NOW);
    }

    static Specialty specialty(UUID id, boolean active) {
        return new Specialty(id, "CODE", "Specialty", null, active);
    }

    static SpecialistSummary specialist(String name, boolean active, UUID... specialtyIds) {
        return new SpecialistSummary(UUID.randomUUID(), name, active, Set.of(specialtyIds), Set.of());
    }
}
