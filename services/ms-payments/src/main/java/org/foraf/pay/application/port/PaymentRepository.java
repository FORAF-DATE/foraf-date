package org.foraf.pay.application.port;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Payment;

public interface PaymentRepository {

    /**
     * Stores a new payment, its hold on the appointment and, if money was already received, its charge, all or
     * nothing. A repeated request stores nothing and returns the payment of the first one.
     *
     * @throws PaymentConflictException if the appointment already has an active payment or the key was used for
     *                                  another request
     */
    Payment create(Payment payment, Movement charge, RequestKey request);

    /**
     * Stores the next version of a payment with the movement it causes, if any, and frees the appointment when the
     * payment no longer holds it.
     *
     * @throws PaymentConflictException if the payment changed since it was read
     */
    void update(Payment payment, Movement movement);

    Optional<Payment> findById(UUID paymentId);

    /** Payments still waiting for the gateway. It may lag behind the latest changes for a moment. */
    List<Payment> findProcessing();

    /** Online payments whose money has not gone back yet. It may lag behind for a moment. */
    List<Payment> findPendingRefunds();

    /** Paid payments of a no-show that can still be refunded, the ones about to run out first. */
    List<Payment> findAwaitingAuthorization(Instant moment);

    /** Paid payments of a no-show whose time to ask for a refund has ended. It may lag behind for a moment. */
    List<Payment> findRefundDeadlineBefore(Instant moment);

    /** The movements of a day of the clinic, oldest first. */
    List<Movement> findMovements(LocalDate day);

    /** The payments of a patient, newest first. */
    List<Payment> findByPatient(UUID patientId);

    /** The active payment of an appointment. */
    Optional<Payment> findByAppointment(UUID appointmentId);
}
