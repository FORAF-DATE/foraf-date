package org.foraf.cord.adapter.scheduling;

import java.time.Duration;
import org.foraf.cord.usecase.ManageResultFiles;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class AbandonedUploadsJob {

    private final ManageResultFiles files;

    AbandonedUploadsJob(ManageResultFiles files) {
        this.files = files;
    }

    @Scheduled(fixedDelayString = "PT15M")
    void discard() {
        files.discardAbandoned(Duration.ofHours(1));
    }
}
