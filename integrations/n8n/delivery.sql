CREATE TABLE welcome_deliveries (
    event_id UUID PRIMARY KEY,
    full_name TEXT NOT NULL CHECK (btrim(full_name) <> ''),
    whatsapp_number TEXT NOT NULL CHECK (whatsapp_number ~ '^[+]5939[0-9]{8}$'),
    status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'PROCESSING', 'SUBMITTED', 'FAILED', 'REVIEW_REQUIRED')),
    received_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
    claimed_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
    provider_message_id TEXT,
    outcome_code TEXT
);

CREATE INDEX ix_welcome_deliveries_pending
    ON welcome_deliveries (whatsapp_number, received_at, event_id) WHERE status = 'PENDING';
