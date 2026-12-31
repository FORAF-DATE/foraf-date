package org.foraf.appt.domain;

import java.util.UUID;

/** Why the system itself cancelled an appointment the clinic can no longer attend. */
public enum ClinicCancellation {
    SERVICE_DEACTIVATED, NO_SPECIALIST;

    /** Who the history names for these cancellations: the clinic, not a person. It makes MS-Payments refund. */
    public static final UUID ACTOR = new UUID(0, 0);
}
