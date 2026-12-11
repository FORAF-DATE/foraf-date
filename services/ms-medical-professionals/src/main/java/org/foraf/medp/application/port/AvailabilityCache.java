package org.foraf.medp.application.port;

import java.util.UUID;

public interface AvailabilityCache {

    /** Drops every cached availability entry of the specialist. */
    void evictSpecialist(UUID specialistId);
}
