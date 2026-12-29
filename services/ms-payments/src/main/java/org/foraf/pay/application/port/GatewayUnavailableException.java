package org.foraf.pay.application.port;

/** The gateway could not answer; the same call may work later. */
public class GatewayUnavailableException extends RuntimeException {

    public GatewayUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
