package org.foraf.mrec.model;

import java.time.Instant;
import java.util.UUID;

/** What MS-Appointments says about an appointment; the names are null when their services did not answer. */
public record AppointmentSummary(UUID appointmentId, UUID patientId, UUID specialistId, String serviceName,
                                 String specialistName, Instant startAt, String status) {

    /** A record is written only while the patient is in the consultation. */
    public boolean acceptsRecord() {
        return "IN_CONSULTATION".equals(status);
    }
}
