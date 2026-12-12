package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.domain.InvalidSpecialistException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistStatus;
import org.foraf.medp.domain.Specialty;
import org.junit.jupiter.api.Test;

class SpecialistUnitTest {

    private static final Instant LATER = Instant.parse("2026-12-12T12:00:00Z");

    @Test
    void registersAnActiveSpecialistWithATrimmedProfile() {
        Specialist specialist = Specialist.register(UUID.randomUUID(), "  Valeria Mendoza ", " msp-oft-0891 ",
                " vmendoza@foraf.org ", List.of(TestData.specialty()), TestData.NOW);

        assertEquals(SpecialistStatus.ACTIVE, specialist.status());
        assertTrue(specialist.isActive());
        assertEquals("Valeria Mendoza", specialist.fullName());
        assertEquals("vmendoza@foraf.org", specialist.contactEmail());
    }

    @Test
    void normalizesTheLicenseNumberToTrimmedUppercase() {
        assertEquals("MSP-OFT-0891", Specialist.normalizeLicenseNumber("  msp-oft-0891 "));
    }

    @Test
    void rejectsABlankLicenseNumberOrFullName() {
        assertThrows(InvalidSpecialistException.class, () -> Specialist.normalizeLicenseNumber("   "));
        assertThrows(InvalidSpecialistException.class, () -> Specialist.register(UUID.randomUUID(), " ",
                "MSP-1", null, List.of(TestData.specialty()), TestData.NOW));
        assertThrows(InvalidSpecialistException.class, () -> Specialist.register(UUID.randomUUID(), "Name",
                null, null, List.of(TestData.specialty()), TestData.NOW));
    }

    @Test
    void treatsABlankContactEmailAsAbsentAndRejectsAMalformedOne() {
        assertNull(Specialist.register(UUID.randomUUID(), "Name", "MSP-1", "  ",
                List.of(TestData.specialty()), TestData.NOW).contactEmail());
        assertThrows(InvalidSpecialistException.class, () -> Specialist.register(UUID.randomUUID(), "Name",
                "MSP-1", "not-an-email", List.of(TestData.specialty()), TestData.NOW));
    }

    @Test
    void requiresAtLeastOneSpecialty() {
        assertThrows(InvalidSpecialistException.class, () -> Specialist.register(UUID.randomUUID(), "Name",
                "MSP-1", null, List.of(), TestData.NOW));
        assertThrows(InvalidSpecialistException.class, () -> Specialist.register(UUID.randomUUID(), "Name",
                "MSP-1", null, null, TestData.NOW));
    }

    @Test
    void removesDuplicatedSpecialties() {
        Specialty retina = TestData.specialty();

        Specialist specialist = Specialist.register(UUID.randomUUID(), "Name", "MSP-1", null,
                List.of(retina, retina), TestData.NOW);

        assertEquals(1, specialist.specialties().size());
    }

    @Test
    void changesStatusWithoutTouchingTheProfile() {
        Specialist active = TestData.activeSpecialist();

        Specialist inactive = active.withStatus(SpecialistStatus.INACTIVE, LATER);

        assertFalse(inactive.isActive());
        assertEquals(active.id(), inactive.id());
        assertEquals(active.professionalLicenseNumber(), inactive.professionalLicenseNumber());
        assertEquals(active.createdAt(), inactive.createdAt());
        assertEquals(LATER, inactive.updatedAt());
    }

    @Test
    void updatesTheProfileKeepingIdentityAndStatus() {
        Specialist inactive = TestData.specialist(UUID.randomUUID(), SpecialistStatus.INACTIVE);

        Specialist updated = inactive.withProfile("New Name", "msp-9", "new@foraf.org",
                List.of(TestData.specialty()), LATER);

        assertEquals(inactive.id(), updated.id());
        assertEquals(inactive.authUserId(), updated.authUserId());
        assertEquals(SpecialistStatus.INACTIVE, updated.status());
        assertEquals("MSP-9", updated.professionalLicenseNumber());
        assertEquals("New Name", updated.fullName());
    }
}
