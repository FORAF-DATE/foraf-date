package org.foraf.appt.application.port;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.foraf.appt.domain.TimeSlot;

public interface SlotProvider {

    /** Working slots of a specialist for a service, before discounting appointments. */
    List<TimeSlot> workingSlots(UUID specialistId, UUID serviceId, LocalDate from, LocalDate to);
}
