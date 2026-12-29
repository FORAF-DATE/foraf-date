package org.foraf.pay.adapter.in.scheduling;

import org.foraf.pay.application.command.ReceiptHandler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Saves the receipts of new movements, and the ones that could not be saved before. */
@Component
class ReceiptJob {

    private final ReceiptHandler receipts;

    ReceiptJob(ReceiptHandler receipts) {
        this.receipts = receipts;
    }

    @Scheduled(fixedDelayString = "${pay.receipt-interval}")
    void save() {
        receipts.saveMissing();
    }
}
