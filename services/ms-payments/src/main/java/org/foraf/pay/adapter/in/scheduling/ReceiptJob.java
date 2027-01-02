package org.foraf.pay.adapter.in.scheduling;

import org.foraf.pay.application.port.JobLock;
import org.foraf.pay.application.command.ReceiptHandler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Saves the receipts of new movements, and the ones that could not be saved before. */
@Component
class ReceiptJob {

    private final ReceiptHandler receipts;
    private final JobLock lock;

    ReceiptJob(ReceiptHandler receipts, JobLock lock) {
        this.receipts = receipts;
        this.lock = lock;
    }

    @Scheduled(fixedDelayString = "${pay.receipt-interval}")
    void save() {
        lock.runAlone("receipts", receipts::saveMissing);
    }
}
