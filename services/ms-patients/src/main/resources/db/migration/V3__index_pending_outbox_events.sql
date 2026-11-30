CREATE INDEX ix_outbox_pending_attempt
    ON outbox (next_attempt_at, created_at, event_id)
    WHERE status = 'PENDING';
