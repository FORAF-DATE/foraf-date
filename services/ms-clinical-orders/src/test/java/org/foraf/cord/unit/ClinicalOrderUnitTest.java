package org.foraf.cord.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.ConflictException;
import org.foraf.cord.domain.ExamCode;
import org.foraf.cord.domain.InvalidOrderException;
import org.foraf.cord.domain.OrderFile;
import org.foraf.cord.domain.OrderStatus;
import org.foraf.cord.domain.OrderType;
import org.junit.jupiter.api.Test;

class ClinicalOrderUnitTest {

    private static final Instant NOW = Instant.parse("2027-01-01T15:00:00Z");
    private static final UUID DOCTOR = UUID.randomUUID();

    private static ClinicalOrder order(OrderType type, ExamCode exam) {
        return ClinicalOrder.issue(UUID.randomUUID(), UUID.randomUUID(), "ana maria Torres", DOCTOR, "Dr. Test", type,
                exam, "Check the macula", "code", "key", NOW);
    }

    @Test
    void anExamNeedsItsTypeAndAReferralDoesNot() {
        assertThrows(InvalidOrderException.class, () -> order(OrderType.EXAM, null));
        assertNull(order(OrderType.REFERRAL, ExamCode.MACULA_OCT).examCode());
    }

    @Test
    void aResultIsReturnedSentAgainAndReviewed() {
        ClinicalOrder uploaded = order(OrderType.EXAM, ExamCode.MACULA_OCT).resultUploaded(NOW);
        ClinicalOrder returned = uploaded.returnResult("Blurred", NOW);

        assertEquals(OrderStatus.RETURNED, returned.status());
        assertEquals(OrderStatus.RETURNED, returned.resultUploaded(NOW).fileRemoved(0, NOW).status());
        ClinicalOrder reviewed = returned.resultUploaded(NOW).review(DOCTOR, NOW);
        assertEquals(OrderStatus.REVIEWED, reviewed.status());
        assertThrows(ConflictException.class, () -> reviewed.resultUploaded(NOW));
    }

    @Test
    void onlyAnOrderWithoutResultsIsCancelled() {
        ClinicalOrder issued = order(OrderType.EXAM, ExamCode.OTHER);
        assertEquals(OrderStatus.CANCELLED, issued.cancel(DOCTOR, "Mistake", NOW).status());
        assertThrows(ConflictException.class, () -> issued.resultUploaded(NOW).cancel(DOCTOR, "Late", NOW));
        assertThrows(ConflictException.class, () -> issued.review(DOCTOR, NOW));
    }

    @Test
    void removingTheLastFileLeavesTheOrderWaiting() {
        ClinicalOrder uploaded = order(OrderType.EXAM, ExamCode.OTHER).resultUploaded(NOW);
        assertEquals(OrderStatus.UPLOADED, uploaded.fileRemoved(1, NOW).status());
        assertEquals(OrderStatus.ISSUED, uploaded.fileRemoved(0, NOW).status());
    }

    @Test
    void thePublicCheckShowsInitialsOnly() {
        assertEquals("A.M.T.", order(OrderType.REFERRAL, null).patientInitials());
    }

    @Test
    void aFileHasAnAllowedTypeAndSizeAndTheContentItAnnounces() {
        assertThrows(InvalidOrderException.class,
                () -> OrderFile.requested(UUID.randomUUID(), "a.exe", "application/x-msdownload", 10, NOW));
        assertThrows(InvalidOrderException.class,
                () -> OrderFile.requested(UUID.randomUUID(), "a.pdf", "application/pdf", OrderFile.MAX_BYTES + 1, NOW));
        OrderFile pdf = OrderFile.requested(UUID.randomUUID(), "a.pdf", "application/pdf", 10, NOW);
        assertTrue(pdf.matches("%PDF-1.7".getBytes()));
        assertFalse(pdf.matches("MZ renamed".getBytes()));
    }
}
