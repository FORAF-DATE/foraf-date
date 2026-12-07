UPDATE outbox
SET status = 'PENDING',
    next_attempt_at = statement_timestamp(),
    acknowledged_at = NULL
WHERE status = 'FAILED';
