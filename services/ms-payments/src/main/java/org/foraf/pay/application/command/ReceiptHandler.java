package org.foraf.pay.application.command;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.foraf.pay.application.port.Appointments;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.application.port.ReceiptRepository;
import org.foraf.pay.application.port.ReceiptStore;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentStatus;
import org.foraf.pay.domain.Receipt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Saves the receipt of every movement. Running it again after a failure finishes what was left. */
@Service
public class ReceiptHandler {

    private static final Logger log = LoggerFactory.getLogger(ReceiptHandler.class);

    private final ReceiptRepository receipts;
    private final ReceiptStore store;
    private final PaymentRepository payments;
    private final Appointments appointments;
    private final ObjectMapper json;
    private final Clock clock = Clock.systemUTC();

    public ReceiptHandler(ReceiptRepository receipts, ReceiptStore store, PaymentRepository payments,
                          Appointments appointments, ObjectMapper json) {
        this.receipts = receipts;
        this.store = store;
        this.payments = payments;
        this.appointments = appointments;
        this.json = json;
    }

    /** One receipt that cannot be saved now does not stop the others. */
    public void saveMissing() {
        for (ReceiptRepository.Missing missing : receipts.missing()) {
            try {
                Receipt receipt = receipts.find(Receipt.idOf(missing.paymentId(), missing.type()))
                        .orElseGet(() -> issue(missing));
                store.saveDocument(receipt.id(), receipt.document());
                receipts.saved(receipt);
            } catch (RuntimeException failure) {
                log.warn("The receipt of payment {} could not be saved yet", missing.paymentId(), failure);
            }
        }
    }

    private Receipt issue(ReceiptRepository.Missing missing) {
        Payment payment = payments.findById(missing.paymentId()).orElseThrow();
        Object appointment = appointmentOf(payment);
        String number = String.format("PAY-%06d", receipts.nextNumber());
        String code = UUID.randomUUID().toString().replace("-", "");
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);

        var paid = new LinkedHashMap<String, Object>();
        paid.put("amount", BigDecimal.valueOf(payment.amountCents(), 2).toPlainString());
        paid.put("currency", payment.currency());
        paid.put("method", payment.method().name());
        paid.put("status", (missing.type() == Movement.Type.CHARGE
                ? PaymentStatus.PAID : PaymentStatus.REFUNDED).name());

        var document = new LinkedHashMap<String, Object>();
        document.put("receiptNumber", number);
        document.put("type", missing.type().name());
        document.put("issuedAt", now.toString());
        document.put("appointment", appointment);
        document.put("payment", paid);
        document.put("verificationCode", code);
        document.put("testMode", true);
        return receipts.keep(new Receipt(Receipt.idOf(payment.id(), missing.type()), payment.id(), missing.type(),
                number, code, now, write(document)));
    }

    /** A voucher repeats what the receipt said, even if the appointment moved since. */
    private Object appointmentOf(Payment payment) {
        return receipts.find(Receipt.idOf(payment.id(), Movement.Type.CHARGE))
                .<Object>map(receipt -> read(receipt.document()).path("appointment"))
                .orElseGet(() -> {
                    Appointments.Details details = appointments.details(payment.appointmentId());
                    return Map.of("id", payment.appointmentId().toString(), "service", details.service(),
                            "specialist", details.specialist(), "startAt", details.startAt().toString());
                });
    }

    private String write(Object document) {
        try {
            return json.writeValueAsString(document);
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("The receipt could not be written", impossible);
        }
    }

    private JsonNode read(String document) {
        try {
            return json.readTree(document);
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("The receipt could not be read", impossible);
        }
    }
}
