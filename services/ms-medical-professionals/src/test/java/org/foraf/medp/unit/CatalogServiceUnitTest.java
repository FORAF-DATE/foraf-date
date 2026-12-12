package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.foraf.medp.domain.CatalogService;
import org.foraf.medp.domain.Specialty;
import org.junit.jupiter.api.Test;

class CatalogServiceUnitTest {

    private final UUID primary = UUID.randomUUID();
    private final UUID compatible = UUID.randomUUID();
    private final CatalogService service = new CatalogService(UUID.randomUUID(), 30, true, primary,
            Set.of(compatible));

    private static Specialty specialty(UUID id) {
        return new Specialty(id, "Specialty", true);
    }

    @Test
    void thePrimaryOrACompatibleSpecialtyMayPerformTheService() {
        assertTrue(service.isPerformedBy(List.of(specialty(primary))));
        assertTrue(service.isPerformedBy(List.of(specialty(UUID.randomUUID()), specialty(compatible))));
    }

    @Test
    void anyOtherSpecialtyMayNot() {
        assertFalse(service.isPerformedBy(List.of(specialty(UUID.randomUUID()))));
        assertFalse(service.isPerformedBy(List.of()));
    }

    @Test
    void aServiceWithoutCompatibleSpecialtiesIsPerformedByThePrimaryOnly() {
        CatalogService only = new CatalogService(UUID.randomUUID(), 30, true, primary, null);

        assertTrue(only.isPerformedBy(List.of(specialty(primary))));
        assertFalse(only.isPerformedBy(List.of(specialty(compatible))));
    }

    @Test
    void theDurationMustBeAtLeastOneMinute() {
        assertThrows(IllegalArgumentException.class,
                () -> new CatalogService(UUID.randomUUID(), 0, true, primary, Set.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new CatalogService(UUID.randomUUID(), -15, true, primary, Set.of()));
    }

    @Test
    void theIdentityAndPrimarySpecialtyAreRequired() {
        assertThrows(NullPointerException.class, () -> new CatalogService(null, 30, true, primary, Set.of()));
        assertThrows(NullPointerException.class,
                () -> new CatalogService(UUID.randomUUID(), 30, true, null, Set.of()));
    }
}
