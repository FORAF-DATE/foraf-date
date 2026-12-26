package org.foraf.appt.infrastructure.scheduling;

import java.time.Clock;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.SlotHeld;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class HoldExpiryJob {

    private final AppointmentRepository appointments;
    private final Clock clock;
    private final TaskScheduler scheduler;

    public HoldExpiryJob(AppointmentRepository appointments, Clock clock, TaskScheduler scheduler) {
        this.appointments = appointments;
        this.clock = clock;
        this.scheduler = scheduler;
    }

    /** Frees the slot at the moment its hold ends, so open screens hear of it then. */
    @TransactionalEventListener
    public void held(SlotHeld hold) {
        scheduler.schedule(this::expire, hold.expiresAt().plusMillis(500));
    }

    /** Covers the holds whose timer was lost in a restart. */
    @Scheduled(fixedDelayString = "PT1M")
    public void expire() {
        appointments.expireStaleHolds(clock.instant());
    }
}
