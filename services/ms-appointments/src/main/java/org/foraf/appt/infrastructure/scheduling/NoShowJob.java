package org.foraf.appt.infrastructure.scheduling;

import org.foraf.appt.application.command.ClinicCommandHandler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NoShowJob {

    private final ClinicCommandHandler clinic;

    public NoShowJob(ClinicCommandHandler clinic) {
        this.clinic = clinic;
    }

    @Scheduled(fixedDelayString = "PT1M")
    public void closeMissed() {
        clinic.closeMissed();
        clinic.closeWaiting();
        clinic.closeConsultations();
    }
}
