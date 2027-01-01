package org.foraf.cord.domain;

/** The state of the order does not allow it. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
