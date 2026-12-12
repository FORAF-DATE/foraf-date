package org.foraf.srvc.domain.exception;

import java.util.UUID;

public class ServiceNotFoundException extends DomainException {

    public ServiceNotFoundException(UUID serviceId) {
        super("Service " + serviceId + " was not found");
    }
}
