package org.foraf.pay.adapter.in.webhook;

import org.foraf.pay.application.command.PaymentResolutionHandler;
import org.foraf.pay.application.port.GatewayUnavailableException;
import org.foraf.pay.application.port.InvalidSignatureException;
import org.foraf.pay.application.port.PaymentConflictException;
import org.foraf.pay.application.port.PaymentGateway;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** Receives the signed notices of the gateway. An error answer makes the gateway send the notice again. */
@RestController
public class GatewayWebhookController {

    private final PaymentGateway gateway;
    private final PaymentResolutionHandler resolution;

    public GatewayWebhookController(PaymentGateway gateway, PaymentResolutionHandler resolution) {
        this.gateway = gateway;
        this.resolution = resolution;
    }

    @PostMapping("/api/v1/payments/webhooks/stripe")
    public void receive(@RequestBody String payload,
                        @RequestHeader(name = "Stripe-Signature", required = false) String signature) {
        gateway.read(payload, signature).ifPresent(resolution::notified);
    }

    @ExceptionHandler(InvalidSignatureException.class)
    ProblemDetail invalidSignature(InvalidSignatureException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(PaymentConflictException.class)
    ProblemDetail conflict(PaymentConflictException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(GatewayUnavailableException.class)
    ProblemDetail unavailable() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "The gateway is not available");
    }
}
