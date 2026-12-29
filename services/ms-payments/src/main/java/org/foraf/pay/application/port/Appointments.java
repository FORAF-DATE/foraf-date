package org.foraf.pay.application.port;

import java.util.UUID;

/** What MS-Payments asks MS-Appointments about the appointment being paid. */
public interface Appointments {

    record Payability(UUID appointmentId, UUID patientId, boolean payable) {
    }

    enum Extension { PAYING, FAILURE }

    Payability payability(UUID appointmentId);

    /** Frees the slot of a held appointment. */
    void releaseHold(UUID appointmentId);

    /** Keeps the slot held longer. */
    void extendHold(UUID appointmentId, Extension reason);
}
