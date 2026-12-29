package org.foraf.pay.adapter.in.messaging;

import java.util.UUID;
import org.foraf.pay.application.command.RefundHandler;
import org.foraf.pay.config.MessagingConfig;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** A refund that fails is retried with backoff and then kept in the dead letter queue. */
@Component
class RefundJobListener {

    private final RefundHandler refunds;

    RefundJobListener(RefundHandler refunds) {
        this.refunds = refunds;
    }

    @RabbitListener(queues = MessagingConfig.REFUND_QUEUE)
    void receive(String paymentId) {
        refunds.issue(UUID.fromString(paymentId));
    }
}
