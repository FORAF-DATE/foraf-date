package org.foraf.srvc.domain.exception;

/** Another service already uses the same code or name. */
public class DuplicateServiceException extends DomainException {

    public DuplicateServiceException(String field, String value) {
        super("A service with " + field + " '" + value + "' already exists");
    }
}
