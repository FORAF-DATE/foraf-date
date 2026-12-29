package org.foraf.pay.application.port;

/** The gateway refused the request; repeating it would not change the answer. */
public class GatewayRejectedException extends RuntimeException {

    public GatewayRejectedException(String message, Throwable cause) {
        super(message, cause);
    }
}
