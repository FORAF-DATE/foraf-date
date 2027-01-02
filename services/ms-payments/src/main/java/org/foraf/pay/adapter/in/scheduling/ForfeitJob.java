package org.foraf.pay.adapter.in.scheduling;

import org.foraf.pay.application.port.JobLock;
import org.foraf.pay.application.command.RefundHandler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ForfeitJob {

    private final RefundHandler refunds;
    private final JobLock lock;

    public ForfeitJob(RefundHandler refunds, JobLock lock) {
        this.refunds = refunds;
        this.lock = lock;
    }

    @Scheduled(initialDelayString = "${pay.forfeit-interval}", fixedDelayString = "${pay.forfeit-interval}")
    public void run() {
        lock.runAlone("forfeit", refunds::forfeitExpired);
    }
}
