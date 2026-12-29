package org.foraf.pay.adapter.in.scheduling;

import org.foraf.pay.application.command.RefundHandler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ForfeitJob {

    private final RefundHandler refunds;

    public ForfeitJob(RefundHandler refunds) {
        this.refunds = refunds;
    }

    @Scheduled(initialDelayString = "${pay.forfeit-interval}", fixedDelayString = "${pay.forfeit-interval}")
    public void run() {
        refunds.forfeitExpired();
    }
}
