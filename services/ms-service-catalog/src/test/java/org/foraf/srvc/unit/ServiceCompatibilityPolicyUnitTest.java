package org.foraf.srvc.unit;

import static org.foraf.srvc.unit.TestData.CORNEA;
import static org.foraf.srvc.unit.TestData.GLAUCOMA;
import static org.foraf.srvc.unit.TestData.RETINA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.foraf.srvc.domain.model.CompatibilityResult;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.RejectionReason;
import org.foraf.srvc.domain.model.SpecialistSummary;
import org.foraf.srvc.domain.policy.ServiceCompatibilityPolicy;
import org.junit.jupiter.api.Test;

class ServiceCompatibilityPolicyUnitTest {

    private final OphthalmicService service = TestData.service(RETINA, Set.of(GLAUCOMA), true);

    @Test
    void aMissingServiceIsRejected() {
        assertEquals(Optional.of(RejectionReason.SERVICE_NOT_FOUND), ServiceCompatibilityPolicy.checkService(null));
    }

    @Test
    void anInactiveServiceIsRejected() {
        assertEquals(Optional.of(RejectionReason.SERVICE_INACTIVE),
                ServiceCompatibilityPolicy.checkService(TestData.service(RETINA, Set.of(), false)));
    }

    @Test
    void anActiveServiceHasNoRejectionOfItsOwn() {
        assertTrue(ServiceCompatibilityPolicy.checkService(service).isEmpty());
    }

    @Test
    void aSpecialistWithThePrimarySpecialtyIsCompatible() {
        CompatibilityResult result = ServiceCompatibilityPolicy.evaluate(service,
                TestData.specialist("Ana", true, RETINA));

        assertTrue(result.compatible());
        assertNull(result.reason());
        assertSame(service, result.service());
    }

    @Test
    void aSpecialistWithACompatibleSpecialtyIsCompatible() {
        assertTrue(ServiceCompatibilityPolicy.evaluate(service, TestData.specialist("Ana", true, GLAUCOMA)).compatible());
    }

    @Test
    void oneMatchingSpecialtyAmongSeveralIsEnough() {
        assertTrue(ServiceCompatibilityPolicy.evaluate(service, TestData.specialist("Ana", true, CORNEA, GLAUCOMA))
                .compatible());
    }

    @Test
    void aSpecialistWithoutAMatchingSpecialtyIsRejected() {
        CompatibilityResult result = ServiceCompatibilityPolicy.evaluate(service,
                TestData.specialist("Ana", true, CORNEA));

        assertFalse(result.compatible());
        assertEquals(RejectionReason.SPECIALTY_MISMATCH, result.reason());
        assertSame(service, result.service());
    }

    @Test
    void aSpecialistWithoutSpecialtiesIsRejectedAsMismatch() {
        assertEquals(RejectionReason.SPECIALTY_MISMATCH,
                ServiceCompatibilityPolicy.evaluate(service, TestData.specialist("Ana", true)).reason());
    }

    @Test
    void anInactiveSpecialistIsRejectedEvenWithAMatchingSpecialty() {
        assertEquals(RejectionReason.SPECIALIST_INACTIVE,
                ServiceCompatibilityPolicy.evaluate(service, TestData.specialist("Ana", false, RETINA)).reason());
    }

    @Test
    void anInactiveSpecialistIsReportedBeforeAMismatch() {
        assertEquals(RejectionReason.SPECIALIST_INACTIVE,
                ServiceCompatibilityPolicy.evaluate(service, TestData.specialist("Ana", false, CORNEA)).reason());
    }

    @Test
    void aMissingSpecialistIsRejected() {
        assertEquals(RejectionReason.SPECIALIST_NOT_FOUND, ServiceCompatibilityPolicy.evaluate(service, null).reason());
    }

    @Test
    void theServiceIsRejectedBeforeTheSpecialistIsConsidered() {
        OphthalmicService inactive = TestData.service(RETINA, Set.of(), false);

        CompatibilityResult result = ServiceCompatibilityPolicy.evaluate(inactive, null);

        assertEquals(RejectionReason.SERVICE_INACTIVE, result.reason());
        assertSame(inactive, result.service());
        assertEquals(RejectionReason.SERVICE_NOT_FOUND, ServiceCompatibilityPolicy.evaluate(null, null).reason());
        assertNull(ServiceCompatibilityPolicy.evaluate(null, null).service());
    }

    @Test
    void matchesComparesAgainstThePrimaryAndCompatibleSpecialties() {
        assertTrue(ServiceCompatibilityPolicy.matches(service, List.of(RETINA)));
        assertTrue(ServiceCompatibilityPolicy.matches(service, List.of(GLAUCOMA)));
        assertFalse(ServiceCompatibilityPolicy.matches(service, List.of(CORNEA)));
        assertFalse(ServiceCompatibilityPolicy.matches(service, List.of()));
    }

    @Test
    void aSpecialistSummaryCopiesAndToleratesMissingSpecialties() {
        assertTrue(new SpecialistSummary(java.util.UUID.randomUUID(), "Ana", true, null, null).specialtyIds().isEmpty());
    }
}
