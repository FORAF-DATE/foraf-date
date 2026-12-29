package org.foraf.pay.adapter.in.scheduling;

import org.foraf.pay.application.command.PaymentResolutionHandler;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.domain.Payment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PaymentReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconciliationJob.class);

    private final PaymentRepository payments;
    private final PaymentResolutionHandler resolution;

    public PaymentReconciliationJob(PaymentRepository payments, PaymentResolutionHandler resolution) {
        this.payments = payments;
        this.resolution = resolution;
    }

    /** One payment that cannot be settled now does not stop the others; it is tried again in the next run. */
    @Scheduled(initialDelayString = "${pay.reconcile-interval}", fixedDelayString = "${pay.reconcile-interval}")
    public void run() {
        for (Payment payment : payments.findProcessing()) {
            try {
                resolution.reconcile(payment.id());
            } catch (RuntimeException failure) {
                log.warn("Payment {} could not be settled yet", payment.id(), failure);
            }
        }
    }
}
