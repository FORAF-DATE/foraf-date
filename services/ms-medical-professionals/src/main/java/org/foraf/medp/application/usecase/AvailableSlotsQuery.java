package org.foraf.medp.application.usecase;

import java.time.LocalDate;
import java.util.UUID;

/** Asks for the slots of a specialist for a service over {@code [from, to]}, in clinic dates. */
public record AvailableSlotsQuery(UUID specialistId, UUID serviceId, LocalDate from, LocalDate to) {
}
