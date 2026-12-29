package org.foraf.pay.application.query;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.foraf.pay.application.port.Patients;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.domain.DailyClosing;
import org.foraf.pay.domain.Movement;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** The cash desk of a day, today of the clinic unless another is asked for. */
@Service
public class MovementQueryHandler {

    /** @param patientName null when the patient has no profile */
    public record Listed(Movement movement, String patientName) {
    }

    public record Closing(LocalDate date, DailyClosing totals) {
    }

    private final PaymentRepository payments;
    private final Patients patients;
    private final Clock clock;

    public MovementQueryHandler(PaymentRepository payments, Patients patients,
                                @Value("${pay.clinic-zone}") ZoneId clinicZone) {
        this.payments = payments;
        this.patients = patients;
        this.clock = Clock.system(clinicZone);
    }

    public List<Listed> movements(LocalDate day) {
        List<Movement> movements = payments.findMovements(orToday(day));
        if (movements.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> names =
                patients.names(movements.stream().map(Movement::patientId).collect(Collectors.toSet()));
        return movements.stream()
                .map(movement -> new Listed(movement, names.get(movement.patientId())))
                .toList();
    }

    public Closing closing(LocalDate day) {
        LocalDate date = orToday(day);
        return new Closing(date, DailyClosing.of(payments.findMovements(date)));
    }

    private LocalDate orToday(LocalDate day) {
        return day == null ? LocalDate.now(clock) : day;
    }
}
