package org.foraf.appt.application.port;

import java.util.List;
import java.util.UUID;

public interface ServiceCatalog {

    /** Specialists that can attend an active service. */
    List<Specialist> specialistsFor(UUID serviceId);

    String serviceName(UUID serviceId);
}
