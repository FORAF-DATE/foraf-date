package org.foraf.appt.application.port;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface ServiceCatalog {

    /** Specialists that can attend an active service. */
    List<Specialist> specialistsFor(UUID serviceId);

    String serviceName(UUID serviceId);

    /** The single price charged for an appointment; zero while nobody has set it. */
    BigDecimal standardPrice();
}
