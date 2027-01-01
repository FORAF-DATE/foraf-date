package org.foraf.medp.application.port;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.foraf.medp.domain.ClinicHours;
import org.foraf.medp.domain.ScheduleBlock;
import org.foraf.medp.domain.WeeklySchedule;

/** Announces the changes to when specialists can be booked. */
public interface ScheduleEventPublisher {

    /** Must be called in the transaction that creates the block. */
    void publishScheduleBlocked(ScheduleBlock block);

    /** Must be called in the transaction that deactivates the specialist. */
    void publishSpecialistDeactivated(UUID specialistId, Instant deactivatedAt);

    /** `days` (1 is Monday) are no longer attended. Must be called in the transaction that replaces the schedule. */
    void publishDaysDeactivated(UUID specialistId, Set<Integer> days);

    /** The weekly hours are now these. Must be called in the transaction that replaces the schedule. */
    void publishHoursChanged(WeeklySchedule schedule);

    /** The clinic opens and closes at these times now. Must be called in the transaction that changes them. */
    void publishClinicHoursChanged(ClinicHours hours);

    /** `serviceIds` are all the specialist performs now. Must be called in the transaction that updates the profile. */
    void publishServicesChanged(UUID specialistId, Set<UUID> serviceIds);

    void publishServiceDeactivated(UUID serviceId);

    /** Free times may have appeared or changed. Must be called in the transaction that changes them. */
    void publishAvailabilityChanged(UUID specialistId);
}
