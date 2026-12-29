package org.foraf.appt.domain;

/** The change is possible for this status but an appointment rule forbids it. */
public class RuleViolationException extends RuntimeException {

    /** Tells clients which rule it was, for the ones they explain differently. */
    public enum Code {
        RULE, DEADLINE_PASSED, MAX_RESCHEDULES, HOLD_EXPIRED, NO_PATIENT_PROFILE, TOO_SOON, BEYOND_HORIZON, PAYMENT_REQUIRED, PAYMENTS_AVAILABLE
    }

    private final Code code;

    public RuleViolationException(String message) {
        this(Code.RULE, message);
    }

    public RuleViolationException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
