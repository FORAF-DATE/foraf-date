package org.foraf.appt.domain;

/** The change is possible for this status but an appointment rule forbids it. */
public class RuleViolationException extends RuntimeException {

    public RuleViolationException(String message) {
        super(message);
    }
}
