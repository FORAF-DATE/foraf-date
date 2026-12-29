package org.foraf.pay.adapter.out.gateway;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.net.Webhook;
import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.application.port.InvalidSignatureException;
import org.foraf.pay.application.port.PaymentGateway;

/** Notices in Stripe's format and signature, which both gateways use. */
final class SignedNotices {

    private static final long TOLERANCE_SECONDS = 300;

    private final ObjectMapper json;
    private final String secret;

    SignedNotices(ObjectMapper json, String secret) {
        this.json = json;
        this.secret = secret;
    }

    Optional<PaymentGateway.Notice> read(String payload, String signature) {
        // Without a secret no notice can be trusted.
        if (secret.isBlank() || signature == null) {
            throw new InvalidSignatureException();
        }
        try {
            Webhook.Signature.verifyHeader(payload, signature, secret, TOLERANCE_SECONDS);
            JsonNode event = json.readTree(payload);
            PaymentGateway.State state = switch (event.path("type").asText()) {
                case "payment_intent.succeeded" -> PaymentGateway.State.SUCCEEDED;
                case "payment_intent.payment_failed" -> PaymentGateway.State.FAILED;
                case "payment_intent.canceled" -> PaymentGateway.State.CANCELLED;
                default -> null;
            };
            JsonNode intent = event.path("data").path("object");
            String payment = intent.path("metadata").path("paymentId").asText();
            if (state == null || payment.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new PaymentGateway.Notice(UUID.fromString(payment), intent.path("id").asText(), state));
        } catch (SignatureVerificationException forged) {
            throw new InvalidSignatureException();
        } catch (JsonProcessingException | IllegalArgumentException unreadable) {
            return Optional.empty();
        }
    }
}
