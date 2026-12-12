package org.foraf.medp.infrastructure.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.domain.AvailableSlot;

/** The bookable slots of a specialist for a service over a range of clinic dates; instants are UTC. */
public record AvailableSlotsResponse(UUID specialistId, UUID serviceId, LocalDate from, LocalDate to,
                                     List<AvailableSlot> slots) {
}
