package org.foraf.srvc.domain.exception;

/** MS-Medical-Professionals rejected the forwarded token; retrying cannot help. */
public class SpecialistAccessDeniedException extends DomainException {

    public SpecialistAccessDeniedException(int status) {
        super("MS-Medical-Professionals rejected the caller with status " + status);
    }
}
