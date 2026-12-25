-- Schedule events for MS-Appointments go to Kafka; the rest keep going to RabbitMQ.
ALTER TABLE event_outbox ADD COLUMN broker VARCHAR(10) NOT NULL DEFAULT 'RABBIT';
ALTER TABLE event_outbox ADD COLUMN message_key VARCHAR(100);
ALTER TABLE event_outbox ADD CONSTRAINT ck_event_outbox_broker CHECK (broker IN ('RABBIT', 'KAFKA'));
