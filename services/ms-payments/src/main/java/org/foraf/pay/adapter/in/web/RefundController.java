package org.foraf.pay.adapter.in.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.foraf.pay.application.command.RefundHandler;
import org.foraf.pay.application.query.RefundQueryHandler;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentStatus;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/payments")
public class RefundController {

    private static final Pattern IDENTIFICATION = Pattern.compile("\\d{10}");

    public record Authorization(@NotBlank @Size(max = 500) String reason) {
    }

    public record PendingAuthorizationView(UUID paymentId, UUID appointmentId, String patientName, String amount,
                                           String currency, String method, Instant appointmentAt, Instant deadline) {
    }

    /** @param authorized false while the administrator has not authorized it: it cannot be delivered yet */
    public record DeskRefundView(UUID paymentId, UUID appointmentId, String amount, String currency,
                                 boolean authorized) {
    }

    public record DeskView(String patientName, List<DeskRefundView> refunds) {
    }

    private final RefundHandler refunds;
    private final RefundQueryHandler queries;

    public RefundController(RefundHandler refunds, RefundQueryHandler queries) {
        this.refunds = refunds;
        this.queries = queries;
    }

    @GetMapping("/refunds/pending-authorization")
    public List<PendingAuthorizationView> pendingAuthorization() {
        return queries.pendingAuthorization().stream()
                .map(found -> {
                    Payment payment = found.payment();
                    return new PendingAuthorizationView(payment.id(), payment.appointmentId(), found.patientName(),
                            amount(payment), payment.currency(), payment.method().name(), found.appointmentAt(),
                            payment.refund().deadline());
                })
                .toList();
    }

    /** An unknown number answers the same as a patient with nothing pending. */
    @GetMapping("/refunds/lookup")
    public DeskView lookup(@RequestParam String identification) {
        if (!IDENTIFICATION.matcher(identification).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The identification number is not valid");
        }
        return queries.atDesk(identification)
                .map(found -> new DeskView(found.patient().fullName(), found.refunds().stream()
                        .map(payment -> new DeskRefundView(payment.id(), payment.appointmentId(), amount(payment),
                                payment.currency(), payment.status() == PaymentStatus.REFUND_PENDING))
                        .toList()))
                .orElseGet(() -> new DeskView(null, List.of()));
    }

    @PostMapping("/{paymentId}/refunds/authorization")
    public PaymentController.PaymentView authorize(@PathVariable UUID paymentId,
                                                   @Valid @RequestBody Authorization request,
                                                   JwtAuthenticationToken caller) {
        return PaymentController.PaymentView.from(refunds.authorize(paymentId, user(caller), request.reason()));
    }

    @PostMapping("/{paymentId}/refunds/delivery")
    public PaymentController.PaymentView deliver(@PathVariable UUID paymentId, JwtAuthenticationToken caller) {
        return PaymentController.PaymentView.from(refunds.deliver(paymentId, user(caller)));
    }

    private static UUID user(JwtAuthenticationToken caller) {
        return UUID.fromString(caller.getToken().getSubject());
    }

    private static String amount(Payment payment) {
        return BigDecimal.valueOf(payment.amountCents(), 2).toPlainString();
    }
}
