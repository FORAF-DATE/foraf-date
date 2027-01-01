package org.foraf.mrec.model;

/** The record, or its appointment, is not in a state that accepts the change. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
