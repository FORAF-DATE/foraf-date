package org.foraf.cord.domain;

/** Something this service needs did not answer. */
public class DependencyUnavailableException extends RuntimeException {

    public DependencyUnavailableException(String message) {
        super(message);
    }
}
