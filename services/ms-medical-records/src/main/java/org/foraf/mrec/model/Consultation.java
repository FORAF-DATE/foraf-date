package org.foraf.mrec.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The record of one appointment. It knows who wrote it and what it still accepts. */
public record Consultation(UUID id, UUID appointmentId, UUID patientId, UUID specialistId, Instant appointmentStart,
                           String serviceName, String specialistName, boolean signed, Instant signedAt, long version,
                           ClinicalContent content, List<Addendum> addenda) {

    public boolean writtenBy(UUID specialist) {
        return specialistId.equals(specialist);
    }

    public void requireAuthor(UUID specialist) {
        if (!writtenBy(specialist)) {
            throw new ForbiddenException("Only the ophthalmologist of the appointment can change its record");
        }
    }

    /** A draft can change only from the version the caller read, so two screens never overwrite each other. */
    public void requireEditable(Long readVersion) {
        if (signed) {
            throw new ConflictException("A signed consultation cannot be changed");
        }
        if (readVersion == null || readVersion != version) {
            throw new ConflictException("The consultation changed since it was opened");
        }
    }

    public void requireSignable(Long readVersion) {
        requireEditable(readVersion);
        if (content.reason().isBlank() || content.diagnosis().isBlank()) {
            throw new ConflictException("The reason and the diagnosis are required to sign");
        }
    }

    public void requireSigned() {
        if (!signed) {
            throw new ConflictException("Notes can only be added to a signed consultation");
        }
    }
}
