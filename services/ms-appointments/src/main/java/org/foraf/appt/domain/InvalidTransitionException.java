package org.foraf.appt.domain;

/** The appointment is not in a status that allows the change. */
public class InvalidTransitionException extends RuntimeException {

    public InvalidTransitionException(AppointmentStatus from, AppointmentStatus to) {
        super("An appointment in status " + from + " cannot become " + to);
    }
}
