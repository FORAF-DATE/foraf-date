package org.foraf.pay.adapter.in.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.foraf.pay.application.query.MovementQueryHandler;
import org.foraf.pay.domain.DailyClosing;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments/movements")
public class MovementController {

    public record MovementView(UUID paymentId, UUID appointmentId, String patientName, String type, String method,
                               String amount, String currency, Instant createdAt) {
    }

    public record TotalsView(String collected, String refunded, String balance) {

        static TotalsView from(DailyClosing.Totals totals) {
            return new TotalsView(amount(totals.collectedCents()), amount(totals.refundedCents()),
                    amount(totals.balanceCents()));
        }
    }

    public record ClosingView(LocalDate date, TotalsView cash, TotalsView online, TotalsView total) {
    }

    private final MovementQueryHandler queries;

    public MovementController(MovementQueryHandler queries) {
        this.queries = queries;
    }

    @GetMapping
    public List<MovementView> ofDay(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return queries.movements(date).stream()
                .map(listed -> new MovementView(listed.movement().paymentId(), listed.movement().appointmentId(),
                        listed.patientName(), listed.movement().type().name(), listed.movement().method().name(),
                        amount(listed.movement().amountCents()), listed.movement().currency(),
                        listed.movement().createdAt()))
                .toList();
    }

    @GetMapping("/daily-closing")
    public ClosingView closing(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        MovementQueryHandler.Closing closing = queries.closing(date);
        return new ClosingView(closing.date(), TotalsView.from(closing.totals().cash()),
                TotalsView.from(closing.totals().online()), TotalsView.from(closing.totals().total()));
    }

    private static String amount(long cents) {
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }
}
