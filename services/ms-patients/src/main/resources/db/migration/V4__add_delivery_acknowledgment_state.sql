ALTER TABLE outbox
    DROP CONSTRAINT outbox_status_check;

ALTER TABLE outbox
    ADD CONSTRAINT ck_outbox_status
        CHECK (status IN ('PENDING', 'PUBLISHED', 'ACKNOWLEDGED', 'FAILED'));

ALTER TABLE outbox
    ADD COLUMN published_at TIMESTAMPTZ,
    ADD COLUMN last_error_code TEXT;

DROP INDEX ix_outbox_pending_attempt;

CREATE INDEX ix_outbox_due_delivery
    ON outbox (next_attempt_at, created_at, event_id)
    WHERE status IN ('PENDING', 'PUBLISHED');
