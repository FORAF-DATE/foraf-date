-- The payment status is told by MS-Payments and is separate from the appointment status.
ALTER TABLE appointments DROP CONSTRAINT ck_appointments_payment_status;
ALTER TABLE appointments ADD CONSTRAINT ck_appointments_payment_status CHECK (payment_status IN
    ('PENDING', 'PROCESSING', 'PAID', 'REFUND_PENDING', 'REFUNDED', 'FORFEITED'));
