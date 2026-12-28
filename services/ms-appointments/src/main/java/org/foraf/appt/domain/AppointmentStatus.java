package org.foraf.appt.domain;

import java.util.Set;

/** Lifecycle of an appointment; each status knows the ones it can move to. */
public enum AppointmentStatus {
    HELD, CONFIRMED, CHECKED_IN, IN_CONSULTATION, COMPLETED, CANCELLED, EXPIRED, NO_SHOW, NOT_ATTENDED;

    public boolean canBecome(AppointmentStatus next) {
        return switch (this) {
            case HELD -> Set.of(CONFIRMED, EXPIRED, CANCELLED).contains(next);
            case CONFIRMED -> Set.of(CHECKED_IN, CANCELLED, NO_SHOW).contains(next);
            case NO_SHOW -> next == CHECKED_IN;
            case CHECKED_IN -> Set.of(IN_CONSULTATION, NOT_ATTENDED).contains(next);
            case NOT_ATTENDED -> next == CONFIRMED;
            case IN_CONSULTATION -> next == COMPLETED;
            case COMPLETED, CANCELLED, EXPIRED -> false;
        };
    }
}
