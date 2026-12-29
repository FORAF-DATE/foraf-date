package org.foraf.pay.application.port;

/** There is no such payment or appointment for the caller. */
public class PaymentNotFoundException extends RuntimeException {

    public PaymentNotFoundException(String message) {
        super(message);
    }
}
