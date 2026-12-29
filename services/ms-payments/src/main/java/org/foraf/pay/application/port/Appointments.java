package org.foraf.pay.application.port;

import java.time.Instant;
import java.util.UUID;

/** What MS-Payments asks MS-Appointments about the appointment being paid. */
public interface Appointments {

    record Payability(UUID appointmentId, UUID patientId, boolean payable) {
    }

    enum Extension { PAYING, FAILURE }

    /** What a receipt says about the appointment. */
    record Details(String service, String specialist, Instant startAt) {
    }

    Payability payability(UUID appointmentId);

    Details details(UUID appointmentId);

    /** Frees the slot of a held appointment. */
    void releaseHold(UUID appointmentId);

    /** Keeps the slot held longer. */
    void extendHold(UUID appointmentId, Extension reason);
}
