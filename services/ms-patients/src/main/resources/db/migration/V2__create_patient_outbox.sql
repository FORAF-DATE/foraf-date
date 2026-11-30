CREATE TABLE outbox (
    event_id UUID PRIMARY KEY,
    patient_profile_id UUID NOT NULL REFERENCES patient_profiles(id),
    event_type TEXT NOT NULL CHECK (event_type = 'PATIENT_PROFILE_COMPLETED'),
    payload JSONB NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACKNOWLEDGED', 'FAILED')),
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    next_attempt_at TIMESTAMPTZ DEFAULT now(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    acknowledged_at TIMESTAMPTZ,
    CONSTRAINT uq_outbox_profile_event UNIQUE (patient_profile_id, event_type)
);
