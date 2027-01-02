package org.foraf.pay.adapter.in.scheduling;

import org.foraf.pay.application.port.JobLock;
import org.foraf.pay.application.command.RefundHandler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Covers an outage longer than the retries of the RabbitMQ job. */
@Component
class RefundRetryJob {

    private final RefundHandler refunds;
    private final JobLock lock;

    RefundRetryJob(RefundHandler refunds, JobLock lock) {
        this.refunds = refunds;
        this.lock = lock;
    }

    @Scheduled(initialDelayString = "${pay.refund-retry-interval}", fixedDelayString = "${pay.refund-retry-interval}")
    void run() {
        lock.runAlone("refund-retry", refunds::retryPending);
    }
}
