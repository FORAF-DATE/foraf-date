package org.foraf.pay.adapter.out.gateway;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.domain.Payment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Stands in for Stripe in development, automated and load tests. No money moves: an attempt stays open until a signed
 * notice says how it ended. It keeps them in memory, for a single instance.
 */
@Component
@ConditionalOnProperty(name = "pay.gateway", havingValue = "fake", matchIfMissing = true)
public class FakeGateway implements PaymentGateway {

    private final Map<String, State> attempts = new ConcurrentHashMap<>();
    private final SignedNotices notices;

    FakeGateway(ObjectMapper json, @Value("${pay.stripe.webhook-secret}") String webhookSecret) {
        this.notices = new SignedNotices(json, webhookSecret);
    }

    @Override
    public Attempt open(Payment payment) {
        String reference = "fake_" + payment.id();
        attempts.putIfAbsent(reference, State.OPEN);
        return new Attempt(reference, reference + "_secret");
    }

    @Override
    public State state(String reference) {
        return attempts.getOrDefault(reference, State.OPEN);
    }

    @Override
    public State cancel(String reference) {
        return attempts.merge(reference, State.CANCELLED,
                (current, cancelled) -> current == State.SUCCEEDED ? current : cancelled);
    }

    @Override
    public boolean refund(Payment payment) {
        return true;
    }

    @Override
    public Optional<Notice> read(String payload, String signature) {
        Optional<Notice> notice = notices.read(payload, signature);
        notice.ifPresent(told -> attempts.put(told.reference(), told.state()));
        return notice;
    }
}
