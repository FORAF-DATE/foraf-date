package org.foraf.srvc.domain.exception;

/** MS-Medical-Professionals could not answer in time, or its circuit is open. */
public class SpecialistDirectoryUnavailableException extends DomainException {

    public SpecialistDirectoryUnavailableException(String message, Throwable cause) {
        super(message);
        initCause(cause);
    }
}
