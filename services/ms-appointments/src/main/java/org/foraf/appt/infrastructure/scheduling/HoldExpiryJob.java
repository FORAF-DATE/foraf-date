package org.foraf.appt.infrastructure.scheduling;

import java.time.Clock;
import org.foraf.appt.application.port.AppointmentRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class HoldExpiryJob {

    private final AppointmentRepository appointments;
    private final Clock clock;

    public HoldExpiryJob(AppointmentRepository appointments, Clock clock) {
        this.appointments = appointments;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "PT1M")
    public void expire() {
        appointments.expireStaleHolds(clock.instant());
    }
}
