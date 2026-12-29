package org.foraf.pay.application.query;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.foraf.pay.application.port.Patients;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentMethod;
import org.foraf.pay.domain.PaymentStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** The refunds staff have to act on. */
@Service
public class RefundQueryHandler {

    /** @param patientName null when the patient has no profile */
    public record Unauthorized(Payment payment, String patientName, Instant appointmentAt) {
    }

    /** @param refunds cash to hand out, or waiting for the administrator */
    public record AtDesk(Patients.Patient patient, List<Payment> refunds) {
    }

    private final PaymentRepository payments;
    private final Patients patients;
    private final Duration window;
    private final Clock clock = Clock.systemUTC();

    public RefundQueryHandler(PaymentRepository payments, Patients patients,
                              @Value("${pay.refund-window}") Duration window) {
        this.payments = payments;
        this.patients = patients;
        this.window = window;
    }

    /** The no-shows that can still be authorized, the ones about to run out first. */
    public List<Unauthorized> pendingAuthorization() {
        List<Payment> waiting = payments.findAwaitingAuthorization(clock.instant());
        if (waiting.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> names = patients.names(waiting.stream().map(Payment::patientId).collect(Collectors.toSet()));
        return waiting.stream()
                .map(payment -> new Unauthorized(payment, names.get(payment.patientId()),
                        payment.refund().deadline().minus(window)))
                .toList();
    }

    public Optional<AtDesk> atDesk(String identificationNumber) {
        Instant now = clock.instant();
        return patients.byIdentification(identificationNumber).map(patient -> new AtDesk(patient,
                payments.findByPatient(patient.patientId()).stream()
                        .filter(payment -> payment.method() == PaymentMethod.COUNTER)
                        .filter(payment -> payment.status() == PaymentStatus.REFUND_PENDING
                                || payment.status() == PaymentStatus.PAID && payment.refund().deadline() != null
                                && now.isBefore(payment.refund().deadline()))
                        .toList()));
    }
}
