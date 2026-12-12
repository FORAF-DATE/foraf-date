package org.foraf.medp.domain;

/** The requested date range of an available slots query is not valid. */
public class InvalidSlotQueryException extends DomainException {

    public InvalidSlotQueryException(String message) {
        super(message);
    }
}
