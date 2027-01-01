package org.foraf.mrec.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.foraf.mrec.model.AppointmentSummary;
import org.foraf.mrec.model.ClinicalContent;
import org.foraf.mrec.model.ConflictException;
import org.foraf.mrec.model.Consultation;
import org.foraf.mrec.model.ForbiddenException;
import org.junit.jupiter.api.Test;

class ConsultationUnitTest {

    private final UUID author = UUID.randomUUID();

    private Consultation consultation(boolean signed, String reason, String diagnosis) {
        return new Consultation(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), author, Instant.now(), null,
                null, signed, signed ? Instant.now() : null, 3,
                new ClinicalContent(reason, diagnosis, "", "", List.of()), List.of());
    }

    @Test
    void onlyItsAuthorCanChangeIt() {
        Consultation draft = consultation(false, "reason", "diagnosis");

        assertDoesNotThrow(() -> draft.requireAuthor(author));
        assertThrows(ForbiddenException.class, () -> draft.requireAuthor(UUID.randomUUID()));
    }

    @Test
    void aDraftChangesOnlyFromTheVersionThatWasRead() {
        Consultation draft = consultation(false, "reason", "diagnosis");

        assertDoesNotThrow(() -> draft.requireEditable(3L));
        assertThrows(ConflictException.class, () -> draft.requireEditable(2L));
        assertThrows(ConflictException.class, () -> draft.requireEditable(null));
    }

    @Test
    void aSignedRecordOnlyAcceptsNotes() {
        Consultation signed = consultation(true, "reason", "diagnosis");

        assertThrows(ConflictException.class, () -> signed.requireEditable(3L));
        assertDoesNotThrow(signed::requireSigned);
        assertThrows(ConflictException.class, () -> consultation(false, "a", "b").requireSigned());
    }

    @Test
    void signingNeedsReasonAndDiagnosis() {
        assertThrows(ConflictException.class, () -> consultation(false, " ", "diagnosis").requireSignable(3L));
        assertThrows(ConflictException.class, () -> consultation(false, "reason", "").requireSignable(3L));
        assertDoesNotThrow(() -> consultation(false, "reason", "diagnosis").requireSignable(3L));
    }

    @Test
    void anAppointmentIsRecordedOnlyDuringItsConsultation() {
        assertTrue(appointment("IN_CONSULTATION").acceptsRecord());
        assertFalse(appointment("COMPLETED").acceptsRecord());
        assertFalse(appointment("CONFIRMED").acceptsRecord());
        assertFalse(appointment("CANCELLED").acceptsRecord());
    }

    private static AppointmentSummary appointment(String status) {
        return new AppointmentSummary(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null, null,
                Instant.now(), status);
    }
}
