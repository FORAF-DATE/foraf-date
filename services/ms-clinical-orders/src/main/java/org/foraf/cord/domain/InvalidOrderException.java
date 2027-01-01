package org.foraf.cord.domain;

/** The data sent cannot make a valid order or file. */
public class InvalidOrderException extends RuntimeException {

    public InvalidOrderException(String message) {
        super(message);
    }
}
