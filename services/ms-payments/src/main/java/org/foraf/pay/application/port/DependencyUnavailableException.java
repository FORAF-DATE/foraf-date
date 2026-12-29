package org.foraf.pay.application.port;

/** A service this one needs did not answer: nothing was charged. */
public class DependencyUnavailableException extends RuntimeException {

    public DependencyUnavailableException(String message) {
        super(message);
    }
}
