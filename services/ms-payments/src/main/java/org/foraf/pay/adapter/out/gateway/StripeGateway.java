package org.foraf.pay.adapter.out.gateway;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.StripeClient;
import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.RateLimitException;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import org.foraf.pay.application.port.GatewayRejectedException;
import org.foraf.pay.application.port.GatewayUnavailableException;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.domain.Payment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Stripe in test mode only: a live key stops the service from starting. */
@Component
@ConditionalOnProperty(name = "pay.gateway", havingValue = "stripe")
public class StripeGateway implements PaymentGateway {

    private final StripeClient stripe;
    private final SignedNotices notices;

    StripeGateway(ObjectMapper json,
                  @Value("${pay.stripe.secret-key}") String secretKey,
                  @Value("${pay.stripe.webhook-secret}") String webhookSecret,
                  @Value("${pay.stripe.api-base}") String apiBase,
                  @Value("${pay.stripe.timeout}") Duration timeout) {
        if (!secretKey.startsWith("sk_test_")) {
            throw new IllegalStateException("pay.stripe.secret-key must be a Stripe test key (sk_test_)");
        }
        var builder = StripeClient.builder()
                .setApiKey(secretKey)
                .setConnectTimeout((int) timeout.toMillis())
                .setReadTimeout((int) timeout.toMillis())
                // Retries are left to Resilience4j.
                .setMaxNetworkRetries(0);
        if (!apiBase.isBlank()) {
            builder.setApiBase(apiBase);
        }
        this.stripe = builder.build();
        this.notices = new SignedNotices(json, webhookSecret);
    }

    @Override
    @Retry(name = "stripe")
    @CircuitBreaker(name = "stripe")
    public Attempt open(Payment payment) {
        var params = PaymentIntentCreateParams.builder()
                .setAmount(payment.amountCents())
                .setCurrency(payment.currency().toLowerCase(Locale.ROOT))
                .addAllowedPaymentMethodType(PaymentIntentCreateParams.AllowedPaymentMethodType.CARD)
                .putMetadata("paymentId", payment.id().toString())
                .putMetadata("appointmentId", payment.appointmentId().toString())
                .build();
        var options = RequestOptions.builder().setIdempotencyKey(payment.id().toString()).build();
        try {
            PaymentIntent intent = stripe.v1().paymentIntents().create(params, options);
            return new Attempt(intent.getId(), intent.getClientSecret());
        } catch (StripeException failure) {
            throw translate(failure);
        }
    }

    @Override
    @Retry(name = "stripe")
    @CircuitBreaker(name = "stripe")
    public State state(String reference) {
        try {
            return state(stripe.v1().paymentIntents().retrieve(reference));
        } catch (StripeException failure) {
            throw translate(failure);
        }
    }

    @Override
    @Retry(name = "stripe")
    @CircuitBreaker(name = "stripe")
    public State cancel(String reference) {
        try {
            return state(stripe.v1().paymentIntents().cancel(reference));
        } catch (StripeException refused) {
            // An attempt that already ended cannot be cancelled: what matters is how it ended.
            try {
                State ended = state(stripe.v1().paymentIntents().retrieve(reference));
                if (ended == State.SUCCEEDED || ended == State.CANCELLED) {
                    return ended;
                }
            } catch (StripeException failure) {
                throw translate(failure);
            }
            throw translate(refused);
        }
    }

    @Override
    @Retry(name = "stripe")
    @CircuitBreaker(name = "stripe")
    public boolean refund(Payment payment) {
        var params = RefundCreateParams.builder()
                .setPaymentIntent(payment.providerPaymentId())
                .putMetadata("paymentId", payment.id().toString())
                .build();
        var options = RequestOptions.builder().setIdempotencyKey("refund-" + payment.id()).build();
        try {
            String status = stripe.v1().refunds().create(params, options).getStatus();
            if ("failed".equals(status) || "canceled".equals(status)) {
                throw new GatewayRejectedException("Stripe could not refund the payment", null);
            }
            return "succeeded".equals(status);
        } catch (StripeException failure) {
            // Stripe forgets the key after a day; by then it says the money is already back.
            if ("charge_already_refunded".equals(failure.getCode())) {
                return true;
            }
            throw translate(failure);
        }
    }

    @Override
    public Optional<Notice> read(String payload, String signature) {
        return notices.read(payload, signature);
    }

    private static State state(PaymentIntent intent) {
        return switch (intent.getStatus()) {
            case "succeeded" -> State.SUCCEEDED;
            case "canceled" -> State.CANCELLED;
            case "requires_payment_method" -> intent.getLastPaymentError() == null ? State.OPEN : State.FAILED;
            default -> State.OPEN;
        };
    }

    private static RuntimeException translate(StripeException failure) {
        Integer status = failure.getStatusCode();
        if (failure instanceof ApiConnectionException || failure instanceof RateLimitException
                || status == null || status >= 500) {
            return new GatewayUnavailableException("Stripe did not answer", failure);
        }
        return new GatewayRejectedException("Stripe refused the request", failure);
    }
}
