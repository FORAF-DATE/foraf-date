package org.foraf.medp.unit;

import java.util.Set;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistStatus;
import org.foraf.medp.domain.Specialty;

/** Fixtures shared by the unit tests. */
final class TestData {

    static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");

    private TestData() {
    }

    static Specialty specialty() {
        return new Specialty(UUID.randomUUID(), "Retina", true);
    }

    static Specialist specialist(UUID authUserId, SpecialistStatus status) {
        return new Specialist(UUID.randomUUID(), authUserId, "Valeria Mendoza", "MSP-OFT-0891",
                "vmendoza@foraf.org", status, List.of(specialty()), Set.of(), NOW, NOW);
    }

    static Specialist activeSpecialist() {
        return specialist(UUID.randomUUID(), SpecialistStatus.ACTIVE);
    }
}
