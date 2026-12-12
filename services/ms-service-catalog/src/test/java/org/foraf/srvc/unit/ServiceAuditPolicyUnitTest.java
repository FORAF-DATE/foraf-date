package org.foraf.srvc.unit;

import static org.foraf.srvc.unit.TestData.CORNEA;
import static org.foraf.srvc.unit.TestData.GLAUCOMA;
import static org.foraf.srvc.unit.TestData.NOW;
import static org.foraf.srvc.unit.TestData.RETINA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.foraf.srvc.domain.model.AuditAction;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.policy.ServiceAuditPolicy;
import org.junit.jupiter.api.Test;

class ServiceAuditPolicyUnitTest {

    private final OphthalmicService base = TestData.service();

    private OphthalmicService with(Set<java.util.UUID> compatible, String name, String description, int duration,
                                   BigDecimal price, boolean preparation) {
        return base.withDetails(base.specialtyId(), compatible, base.code(), name, description, duration, price,
                preparation, NOW.plusSeconds(1));
    }

    @Test
    void anIdenticalUpdateProducesNoAction() {
        assertTrue(ServiceAuditPolicy.actionsForUpdate(base, with(base.compatibleSpecialtyIds(), base.name(),
                base.description(), base.durationMinutes(), base.price(), base.requiresPreparation())).isEmpty());
    }

    @Test
    void aPriceChangeIsAuditedAsPriceChangedOnly() {
        OphthalmicService updated = with(base.compatibleSpecialtyIds(), base.name(), base.description(),
                base.durationMinutes(), new BigDecimal("50.00"), base.requiresPreparation());

        assertEquals(List.of(AuditAction.PRICE_CHANGED), ServiceAuditPolicy.actionsForUpdate(base, updated));
    }

    @Test
    void thePriceIsComparedByValueNotByScale() {
        OphthalmicService updated = with(base.compatibleSpecialtyIds(), base.name(), base.description(),
                base.durationMinutes(), new BigDecimal("45.5"), base.requiresPreparation());

        assertTrue(ServiceAuditPolicy.actionsForUpdate(base, updated).isEmpty());
    }

    @Test
    void anyOtherDetailChangeIsAuditedAsUpdated() {
        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base,
                with(base.compatibleSpecialtyIds(), "Another name", base.description(), base.durationMinutes(),
                        base.price(), base.requiresPreparation())));
        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base,
                with(base.compatibleSpecialtyIds(), base.name(), "Another description", base.durationMinutes(),
                        base.price(), base.requiresPreparation())));
        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base,
                with(base.compatibleSpecialtyIds(), base.name(), base.description(), 45, base.price(),
                        base.requiresPreparation())));
        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base,
                with(base.compatibleSpecialtyIds(), base.name(), base.description(), base.durationMinutes(),
                        base.price(), !base.requiresPreparation())));
    }

    @Test
    void aChangedPrimarySpecialtyIsAuditedAsUpdated() {
        OphthalmicService updated = base.withDetails(CORNEA, base.compatibleSpecialtyIds(), base.code(), base.name(),
                base.description(), base.durationMinutes(), base.price(), base.requiresPreparation(), NOW);

        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base, updated));
    }

    @Test
    void aChangedCompatibleSetIsAuditedAsUpdated() {
        OphthalmicService updated = with(Set.of(GLAUCOMA, CORNEA), base.name(), base.description(),
                base.durationMinutes(), base.price(), base.requiresPreparation());

        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base, updated));
    }

    @Test
    void theSamePrimarySpecialtyInTheCompatibleSetChangesNothing() {
        OphthalmicService updated = with(Set.of(GLAUCOMA, RETINA), base.name(), base.description(),
                base.durationMinutes(), base.price(), base.requiresPreparation());

        assertTrue(ServiceAuditPolicy.actionsForUpdate(base, updated).isEmpty());
    }

    @Test
    void anUpdateThatChangesPriceAndDetailsProducesBothActions() {
        OphthalmicService updated = with(base.compatibleSpecialtyIds(), "Another name", base.description(),
                base.durationMinutes(), new BigDecimal("60"), base.requiresPreparation());

        assertEquals(List.of(AuditAction.UPDATED, AuditAction.PRICE_CHANGED),
                ServiceAuditPolicy.actionsForUpdate(base, updated));
    }

    @Test
    void mapsTheStatusToItsAction() {
        assertEquals(AuditAction.ACTIVATED, ServiceAuditPolicy.actionForStatus(true));
        assertEquals(AuditAction.DEACTIVATED, ServiceAuditPolicy.actionForStatus(false));
    }
}
