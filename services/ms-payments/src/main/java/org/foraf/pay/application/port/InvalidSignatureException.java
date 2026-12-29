package org.foraf.pay.application.port;

public class InvalidSignatureException extends RuntimeException {

    public InvalidSignatureException() {
        super("The signature is not valid");
    }
}
