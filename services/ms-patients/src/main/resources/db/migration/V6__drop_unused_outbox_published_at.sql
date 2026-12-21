-- Nothing writes or reads the publication time; delivery is tracked by status and acknowledged_at.
ALTER TABLE outbox
    DROP COLUMN published_at;
