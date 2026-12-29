package org.foraf.pay.adapter.in.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.foraf.pay.application.command.PaymentCommandHandler;
import org.foraf.pay.application.query.PaymentQueryHandler;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentStatus;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._-]{8,100}");

    public record PaymentRequest(@NotNull UUID appointmentId) {
    }

    public record PaymentView(UUID paymentId, UUID appointmentId, String amount, String currency, String method,
                              String status, Instant createdAt, Instant refundDeadline) {

        static PaymentView from(Payment payment) {
            return new PaymentView(payment.id(), payment.appointmentId(),
                    java.math.BigDecimal.valueOf(payment.amountCents(), 2).toPlainString(), payment.currency(),
                    payment.method().name(), shown(payment.status()), payment.createdAt(),
                    payment.refund().deadline());
        }

        /** Waiting for the gateway is only of interest here: whoever pays still has the payment pending. */
        private static String shown(PaymentStatus status) {
            return (status == PaymentStatus.PROCESSING ? PaymentStatus.PENDING : status).name();
        }
    }

    public record IntentView(PaymentView payment, String clientSecret) {
    }

    private final PaymentCommandHandler commands;
    private final PaymentQueryHandler queries;

    public PaymentController(PaymentCommandHandler commands, PaymentQueryHandler queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @PostMapping("/intents")
    @ResponseStatus(HttpStatus.CREATED)
    public IntentView start(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody PaymentRequest request,
                            JwtAuthenticationToken caller) {
        PaymentCommandHandler.Started started =
                commands.startOnline(request.appointmentId(), valid(key), caller(caller));
        return new IntentView(PaymentView.from(started.payment()), started.clientSecret());
    }

    @PostMapping("/intents/{paymentId}/cancel")
    public PaymentView cancel(@PathVariable UUID paymentId, JwtAuthenticationToken caller) {
        return PaymentView.from(commands.cancel(paymentId, caller(caller)));
    }

    @PostMapping("/counter")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentView counter(@RequestHeader("Idempotency-Key") String key,
                               @Valid @RequestBody PaymentRequest request, JwtAuthenticationToken caller) {
        return PaymentView.from(commands.registerAtCounter(request.appointmentId(), valid(key), caller(caller)));
    }

    @GetMapping("/appointments/{appointmentId}")
    public PaymentView ofAppointment(@PathVariable UUID appointmentId, JwtAuthenticationToken caller) {
        boolean patient = "PATIENT".equals(caller.getToken().getClaimAsString("role"));
        return PaymentView.from(queries.ofAppointment(appointmentId, patient ? caller(caller).userId() : null));
    }

    @GetMapping("/me")
    public List<PaymentView> mine(JwtAuthenticationToken caller) {
        return queries.ofPatient(caller(caller).userId()).stream().map(PaymentView::from).toList();
    }

    private static PaymentCommandHandler.Caller caller(JwtAuthenticationToken token) {
        return new PaymentCommandHandler.Caller(UUID.fromString(token.getToken().getSubject()),
                token.getToken().getTokenValue());
    }

    private static String valid(String key) {
        if (!KEY.matcher(key).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The Idempotency-Key is not valid");
        }
        return key;
    }
}
