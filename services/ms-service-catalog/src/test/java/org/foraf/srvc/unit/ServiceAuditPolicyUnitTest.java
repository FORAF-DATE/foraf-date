package org.foraf.srvc.unit;

import static org.foraf.srvc.unit.TestData.CORNEA;
import static org.foraf.srvc.unit.TestData.GLAUCOMA;
import static org.foraf.srvc.unit.TestData.NOW;
import static org.foraf.srvc.unit.TestData.RETINA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.foraf.srvc.domain.model.AuditAction;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.policy.ServiceAuditPolicy;
import org.junit.jupiter.api.Test;

class ServiceAuditPolicyUnitTest {

    private final OphthalmicService base = TestData.service();

    private OphthalmicService with(Set<java.util.UUID> compatible, String name, String description, int duration,
                                   boolean preparation) {
        return base.withDetails(base.specialtyId(), compatible, base.code(), name, description, duration,
                preparation, NOW.plusSeconds(1));
    }

    @Test
    void anIdenticalUpdateProducesNoAction() {
        assertTrue(ServiceAuditPolicy.actionsForUpdate(base, with(base.compatibleSpecialtyIds(), base.name(),
                base.description(), base.durationMinutes(), base.requiresPreparation())).isEmpty());
    }

    @Test
    void anyOtherDetailChangeIsAuditedAsUpdated() {
        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base,
                with(base.compatibleSpecialtyIds(), "Another name", base.description(), base.durationMinutes(),
                        base.requiresPreparation())));
        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base,
                with(base.compatibleSpecialtyIds(), base.name(), "Another description", base.durationMinutes(),
                        base.requiresPreparation())));
        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base,
                with(base.compatibleSpecialtyIds(), base.name(), base.description(), 45,
                        base.requiresPreparation())));
        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base,
                with(base.compatibleSpecialtyIds(), base.name(), base.description(), base.durationMinutes(),
                        !base.requiresPreparation())));
    }

    @Test
    void aChangedPrimarySpecialtyIsAuditedAsUpdated() {
        OphthalmicService updated = base.withDetails(CORNEA, base.compatibleSpecialtyIds(), base.code(), base.name(),
                base.description(), base.durationMinutes(), base.requiresPreparation(), NOW);

        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base, updated));
    }

    @Test
    void aChangedCompatibleSetIsAuditedAsUpdated() {
        OphthalmicService updated = with(Set.of(GLAUCOMA, CORNEA), base.name(), base.description(),
                base.durationMinutes(), base.requiresPreparation());

        assertEquals(List.of(AuditAction.UPDATED), ServiceAuditPolicy.actionsForUpdate(base, updated));
    }

    @Test
    void theSamePrimarySpecialtyInTheCompatibleSetChangesNothing() {
        OphthalmicService updated = with(Set.of(GLAUCOMA, RETINA), base.name(), base.description(),
                base.durationMinutes(), base.requiresPreparation());

        assertTrue(ServiceAuditPolicy.actionsForUpdate(base, updated).isEmpty());
    }

    @Test
    void mapsTheStatusToItsAction() {
        assertEquals(AuditAction.ACTIVATED, ServiceAuditPolicy.actionForStatus(true));
        assertEquals(AuditAction.DEACTIVATED, ServiceAuditPolicy.actionForStatus(false));
    }
}
