package org.foraf.medp.application.port;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.medp.domain.AvailableSlot;

public interface AvailabilityCache {

    /** The cached slots of a query, or empty on a miss; a cache outage is a miss and never fails the caller. */
    Optional<List<AvailableSlot>> findSlots(UUID specialistId, UUID serviceId, LocalDate from, LocalDate to);

    /** Caches the slots of a query, empty ones included; a cache outage is ignored. */
    /** Drops the cached slots of one service for every specialist. */
    void evictService(UUID serviceId);

    void putSlots(UUID specialistId, UUID serviceId, LocalDate from, LocalDate to, List<AvailableSlot> slots);

    /** Drops every cached availability entry of the specialist. */
    void evictSpecialist(UUID specialistId);
}
