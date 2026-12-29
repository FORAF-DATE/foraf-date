package org.foraf.pay.adapter.in.web;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.application.query.ReceiptQueryHandler;
import org.foraf.pay.domain.Movement;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
public class ReceiptController {

    /** Public, so it says nothing about the person or the appointment. */
    public record VerificationView(String receiptNumber, String type, Instant issuedAt, String status) {
    }

    private final ReceiptQueryHandler queries;

    public ReceiptController(ReceiptQueryHandler queries) {
        this.queries = queries;
    }

    /** {@code type} is CHARGE for the payment receipt and REFUND for the refund voucher. */
    @GetMapping("/{paymentId}/receipt")
    public ResponseEntity<?> document(@PathVariable UUID paymentId,
                                      @RequestParam(defaultValue = "CHARGE") Movement.Type type,
                                      JwtAuthenticationToken caller) {
        return ready(queries.receipt(paymentId, type, ownerOnly(caller))
                .map(receipt -> ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                        .body(receipt.document())));
    }

    @GetMapping("/{paymentId}/receipt.pdf")
    public ResponseEntity<?> pdf(@PathVariable UUID paymentId,
                                 @RequestParam(defaultValue = "CHARGE") Movement.Type type,
                                 JwtAuthenticationToken caller) {
        return ready(queries.pdf(paymentId, type, ownerOnly(caller))
                .map(file -> ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"receipt.pdf\"")
                        .body(file)));
    }

    @GetMapping("/receipts/verify/{code}")
    public VerificationView verify(@PathVariable String code) {
        ReceiptQueryHandler.Verified found = queries.verify(code);
        return new VerificationView(found.receipt().number(), found.receipt().type().name(),
                found.receipt().issuedAt(), found.refunded() ? "REFUNDED" : "VALID");
    }

    private static ResponseEntity<?> ready(Optional<? extends ResponseEntity<?>> response) {
        if (response.isPresent()) {
            return response.get();
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("code", "BEING_GENERATED"));
    }

    private static UUID ownerOnly(JwtAuthenticationToken caller) {
        boolean patient = "PATIENT".equals(caller.getToken().getClaimAsString("role"));
        return patient ? UUID.fromString(caller.getToken().getSubject()) : null;
    }
}
