package org.foraf.medp.domain;

/** MS-Service-Catalog could not be reached and no recent service data is known. */
public class ServiceCatalogUnavailableException extends DomainException {

    public ServiceCatalogUnavailableException(String message, Throwable cause) {
        super(message);
        initCause(cause);
    }
}
