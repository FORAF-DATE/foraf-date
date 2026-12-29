-- A payment the patient gave up.
ALTER TABLE appointments DROP CONSTRAINT ck_appointments_payment_status;
ALTER TABLE appointments ADD CONSTRAINT ck_appointments_payment_status CHECK (payment_status IN
    ('PENDING', 'PROCESSING', 'PAID', 'REFUND_PENDING', 'REFUNDED', 'FORFEITED', 'CANCELLED'));
