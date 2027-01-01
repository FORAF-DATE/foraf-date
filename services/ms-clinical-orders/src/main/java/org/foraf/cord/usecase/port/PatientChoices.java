package org.foraf.cord.usecase.port;

import java.time.Instant;
import java.util.UUID;

/** Which ophthalmologist each patient has chosen, as MS-Appointments announces it. */
public interface PatientChoices {

    /** False when it changed nothing: a repeated or older announcement. */
    boolean record(UUID appointmentId, UUID patientId, UUID specialistId, Instant startAt, boolean active,
                   Instant occurredAt);
}
