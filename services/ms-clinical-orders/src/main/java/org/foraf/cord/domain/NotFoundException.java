package org.foraf.cord.domain;

/** The order or what it refers to does not exist for this caller. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
