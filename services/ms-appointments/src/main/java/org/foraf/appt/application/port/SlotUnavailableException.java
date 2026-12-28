package org.foraf.appt.application.port;

/** The time cannot be taken: someone else has it, or the patient is busy. */
public class SlotUnavailableException extends RuntimeException {

    /** Tells clients which of those it was. */
    public enum Code { SLOT_TAKEN, PATIENT_OVERLAP, ALREADY_HOLDING, DUPLICATE_REQUEST, NOT_OFFERED,
        APPOINTMENT_CHANGED }

    private final Code code;

    public SlotUnavailableException(String message) {
        this(Code.SLOT_TAKEN, message);
    }

    public SlotUnavailableException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
