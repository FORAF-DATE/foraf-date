package org.foraf.mrec.model;

/** The account is not the ophthalmologist this record or history belongs to. */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
