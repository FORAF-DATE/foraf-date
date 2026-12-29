package org.foraf.appt.infrastructure.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.foraf.appt.application.command.HoldCommandHandler;
import org.foraf.appt.application.command.PaymentHoldHandler;
import org.foraf.appt.application.query.AppointmentQueryHandler;
import org.foraf.appt.application.query.PayabilityQueryHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** For MS-Payments, which proves itself with a shared secret instead of a user token. */
@RestController
@RequestMapping("/internal/v1/appointments")
public class InternalPaymentController {

    private final PayabilityQueryHandler payability;
    private final byte[] secret;

    private final AppointmentQueryHandler appointments;
    private final PaymentHoldHandler holds;
    private final HoldCommandHandler slots;

    public InternalPaymentController(PayabilityQueryHandler payability, PaymentHoldHandler holds,
                                     HoldCommandHandler slots, AppointmentQueryHandler appointments,
                                     @Value("${appt.internal.shared-secret}") String secret) {
        this.payability = payability;
        this.appointments = appointments;
        this.holds = holds;
        this.slots = slots;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/{id}/payability")
    public PayabilityQueryHandler.Payability payability(
            @RequestHeader(name = "X-Internal-Secret", required = false) String presented, @PathVariable UUID id) {
        authenticate(presented);
        return payability.of(id);
    }

    @GetMapping("/{id}/receipt-details")
    public AppointmentQueryHandler.ReceiptDetails receiptDetails(
            @RequestHeader(name = "X-Internal-Secret", required = false) String presented, @PathVariable UUID id) {
        authenticate(presented);
        return appointments.receiptDetails(id);
    }

    @PostMapping("/{id}/hold-extension")
    public PayabilityQueryHandler.Payability extend(
            @RequestHeader(name = "X-Internal-Secret", required = false) String presented, @PathVariable UUID id,
            @Valid @RequestBody Extension extension) {
        authenticate(presented);
        holds.extend(id, extension.reason());
        return payability.of(id);
    }

    @DeleteMapping("/{id}/hold")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@RequestHeader(name = "X-Internal-Secret", required = false) String presented,
                        @PathVariable UUID id) {
        authenticate(presented);
        slots.releaseUnpaid(id);
    }

    private void authenticate(String presented) {
        // An empty secret turns the endpoints off.
        if (secret.length == 0 || presented == null
                || !MessageDigest.isEqual(secret, presented.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }

    public record Extension(@NotNull PaymentHoldHandler.Reason reason) {
    }
}
