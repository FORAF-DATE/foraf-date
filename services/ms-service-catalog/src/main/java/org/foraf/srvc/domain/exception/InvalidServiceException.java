package org.foraf.srvc.domain.exception;

/** The service data breaks a catalog rule (blank text, non-positive duration, negative price, ...). */
public class InvalidServiceException extends DomainException {

    public InvalidServiceException(String message) {
        super(message);
    }
}
