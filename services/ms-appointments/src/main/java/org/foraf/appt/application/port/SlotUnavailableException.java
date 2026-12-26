package org.foraf.appt.application.port;

/** The time cannot be taken: someone else has it, or the patient is busy. */
public class SlotUnavailableException extends RuntimeException {

    public SlotUnavailableException(String message) {
        super(message);
    }
}
