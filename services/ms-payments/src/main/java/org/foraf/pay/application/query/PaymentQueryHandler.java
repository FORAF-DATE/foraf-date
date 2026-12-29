package org.foraf.pay.application.query;

import java.util.List;
import java.util.UUID;
import org.foraf.pay.application.port.PaymentNotFoundException;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.domain.Payment;
import org.springframework.stereotype.Service;

@Service
public class PaymentQueryHandler {

    private final PaymentRepository payments;

    public PaymentQueryHandler(PaymentRepository payments) {
        this.payments = payments;
    }

    /** @param owner the patient asking, or null for the cash desk; another patient's payment is reported missing */
    public Payment ofAppointment(UUID appointmentId, UUID owner) {
        return payments.findByAppointment(appointmentId)
                .filter(found -> owner == null || found.patientId().equals(owner))
                .orElseThrow(() -> new PaymentNotFoundException("The appointment has no payment"));
    }

    public List<Payment> ofPatient(UUID patientId) {
        return payments.findByPatient(patientId);
    }
}
