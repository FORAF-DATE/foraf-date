package org.foraf.pay.adapter.in.scheduling;

import org.foraf.pay.application.command.RefundHandler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Covers an outage longer than the retries of the RabbitMQ job. */
@Component
class RefundRetryJob {

    private final RefundHandler refunds;

    RefundRetryJob(RefundHandler refunds) {
        this.refunds = refunds;
    }

    @Scheduled(initialDelayString = "${pay.refund-retry-interval}", fixedDelayString = "${pay.refund-retry-interval}")
    void run() {
        refunds.retryPending();
    }
}
