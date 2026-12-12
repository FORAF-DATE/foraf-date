package org.foraf.srvc.unit;

import static org.foraf.srvc.unit.TestData.CORNEA;
import static org.foraf.srvc.unit.TestData.GLAUCOMA;
import static org.foraf.srvc.unit.TestData.NOW;
import static org.foraf.srvc.unit.TestData.RETINA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.foraf.srvc.domain.exception.InvalidServiceException;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OphthalmicServiceUnitTest {

    private static OphthalmicService create(String code, String name, int duration, BigDecimal price) {
        return TestData.create(RETINA, null, code, name, duration, price);
    }

    @Test
    void createsAnActiveServiceWithNormalizedFields() {
        OphthalmicService service = OphthalmicService.create(RETINA, null, "  oct-retina ", "  OCT Retina ", "  Scan  ", 30,
                new BigDecimal("45.5"), true, " admin-1 ", NOW);

        assertEquals("OCT-RETINA", service.code());
        assertEquals("OCT Retina", service.name());
        assertEquals("Scan", service.description());
        assertEquals(new BigDecimal("45.50"), service.price());
        assertEquals("admin-1", service.createdBy());
        assertTrue(service.active());
        assertEquals(NOW, service.createdAt());
        assertEquals(NOW, service.updatedAt());
    }

    @Test
    void acceptsAFreeService() {
        assertEquals(new BigDecimal("0.00"), create("FREE", "Free screening", 10, BigDecimal.ZERO).price());
    }

    @Test
    void acceptsThePriceCeiling() {
        assertEquals(OphthalmicService.PRICE_MAX, create("MAX", "Max", 10, OphthalmicService.PRICE_MAX).price());
    }

    @Test
    void roundsThePriceToTwoDecimals() {
        assertEquals(new BigDecimal("10.01"), create("R", "Round", 10, new BigDecimal("10.005")).price());
    }

    @Test
    void rejectsANegativePrice() {
        assertThrows(InvalidServiceException.class, () -> create("NEG", "Negative", 10, new BigDecimal("-0.01")));
    }

    @Test
    void acceptsAPriceThatRoundsToZero() {
        assertEquals(new BigDecimal("0.00"), create("TINY", "Tiny", 10, new BigDecimal("-0.004")).price());
    }

    @Test
    void rejectsAPriceAboveTheCeiling() {
        assertThrows(InvalidServiceException.class,
                () -> create("BIG", "Big", 10, OphthalmicService.PRICE_MAX.add(new BigDecimal("0.01"))));
    }

    @Test
    void rejectsAMissingPrice() {
        assertThrows(InvalidServiceException.class, () -> create("NP", "No price", 10, null));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, -30})
    void rejectsANonPositiveDuration(int duration) {
        assertThrows(InvalidServiceException.class, () -> create("DUR", "Duration", duration, BigDecimal.ONE));
    }

    @Test
    void acceptsTheShortestDuration() {
        assertEquals(1, create("ONE", "One minute", 1, BigDecimal.ONE).durationMinutes());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void rejectsABlankCode(String code) {
        assertThrows(InvalidServiceException.class, () -> create(code, "Name", 10, BigDecimal.ONE));
    }

    @Test
    void rejectsAMissingCodeOrName() {
        assertThrows(InvalidServiceException.class, () -> create(null, "Name", 10, BigDecimal.ONE));
        assertThrows(InvalidServiceException.class, () -> create("CODE", null, 10, BigDecimal.ONE));
    }

    @Test
    void rejectsABlankName() {
        assertThrows(InvalidServiceException.class, () -> create("CODE", "  ", 10, BigDecimal.ONE));
    }

    @Test
    void enforcesTheCodeAndNameLengthLimits() {
        assertEquals(OphthalmicService.CODE_MAX_LENGTH,
                create("A".repeat(OphthalmicService.CODE_MAX_LENGTH), "Name", 10, BigDecimal.ONE).code().length());
        assertThrows(InvalidServiceException.class,
                () -> create("A".repeat(OphthalmicService.CODE_MAX_LENGTH + 1), "Name", 10, BigDecimal.ONE));
        assertEquals(OphthalmicService.NAME_MAX_LENGTH,
                create("CODE", "N".repeat(OphthalmicService.NAME_MAX_LENGTH), 10, BigDecimal.ONE).name().length());
        assertThrows(InvalidServiceException.class,
                () -> create("CODE", "N".repeat(OphthalmicService.NAME_MAX_LENGTH + 1), 10, BigDecimal.ONE));
    }

    @Test
    void rejectsAMissingSpecialty() {
        assertThrows(InvalidServiceException.class,
                () -> TestData.create(null, null, "CODE", "Name", 10, BigDecimal.ONE));
    }

    @Test
    void rejectsABlankCreator() {
        assertThrows(InvalidServiceException.class, () -> OphthalmicService.create(RETINA, null, "CODE", "Name", null, 10,
                BigDecimal.ONE, false, " ", NOW));
    }

    @Test
    void storesABlankDescriptionAsNull() {
        assertNull(OphthalmicService.create(RETINA, null, "CODE", "Name", "   ", 10, BigDecimal.ONE, false, "a", NOW)
                .description());
    }

    @Test
    void treatsMissingCompatibleSpecialtiesAsNone() {
        assertTrue(TestData.create(RETINA, null, "A", "A", 10, BigDecimal.ONE).compatibleSpecialtyIds().isEmpty());
        assertTrue(TestData.create(RETINA, Set.of(), "B", "B", 10, BigDecimal.ONE).compatibleSpecialtyIds().isEmpty());
    }

    @Test
    void dropsThePrimarySpecialtyFromTheCompatibleOnes() {
        OphthalmicService service = TestData.create(RETINA, Set.of(RETINA, GLAUCOMA), "A", "A", 10, BigDecimal.ONE);

        assertEquals(Set.of(GLAUCOMA), service.compatibleSpecialtyIds());
    }

    @Test
    void rejectsANullCompatibleSpecialtyId() {
        Set<UUID> withNull = new HashSet<>();
        withNull.add(GLAUCOMA);
        withNull.add(null);

        assertThrows(InvalidServiceException.class, () -> TestData.create(RETINA, withNull, "A", "A", 10, BigDecimal.ONE));
    }

    @Test
    void keepsAnImmutableCopyOfTheCompatibleSpecialties() {
        Set<UUID> source = new HashSet<>(Set.of(GLAUCOMA));
        OphthalmicService service = TestData.create(RETINA, source, "A", "A", 10, BigDecimal.ONE);

        source.add(CORNEA);

        assertEquals(Set.of(GLAUCOMA), service.compatibleSpecialtyIds());
        assertThrows(UnsupportedOperationException.class, () -> service.compatibleSpecialtyIds().add(CORNEA));
    }

    @Test
    void withDetailsKeepsIdentityStatusAndCreationData() {
        OphthalmicService inactive = TestData.service(RETINA, Set.of(), false);
        Instant later = NOW.plusSeconds(60);

        OphthalmicService updated = inactive.withDetails(GLAUCOMA, Set.of(CORNEA), "new", "New name", null, 15,
                new BigDecimal("9"), false, later);

        assertEquals(inactive.id(), updated.id());
        assertFalse(updated.active());
        assertEquals(inactive.createdBy(), updated.createdBy());
        assertEquals(inactive.createdAt(), updated.createdAt());
        assertEquals(later, updated.updatedAt());
        assertEquals("NEW", updated.code());
        assertEquals(Set.of(CORNEA), updated.compatibleSpecialtyIds());
    }

    @Test
    void withDetailsRevalidatesTheNewValues() {
        OphthalmicService service = TestData.service();

        assertThrows(InvalidServiceException.class, () -> service.withDetails(RETINA, null, "C", "N", null, 0,
                BigDecimal.ONE, false, NOW));
    }

    @Test
    void withActiveChangesOnlyTheStatusAndTimestamp() {
        OphthalmicService service = TestData.service();
        Instant later = NOW.plusSeconds(5);

        OphthalmicService deactivated = service.withActive(false, later);

        assertFalse(deactivated.active());
        assertEquals(later, deactivated.updatedAt());
        assertEquals(service.price(), deactivated.price());
        assertEquals(service.compatibleSpecialtyIds(), deactivated.compatibleSpecialtyIds());
    }
}
