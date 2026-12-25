-- Lets the exclusion constraints compare UUIDs with "=" inside a GiST index.
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE appointments (
    id UUID PRIMARY KEY,
    patient_id UUID NOT NULL,
    specialist_id UUID NOT NULL,
    service_id UUID NOT NULL,
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL,
    payment_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    hold_expires_at TIMESTAMPTZ,
    check_in_token UUID,
    checked_in_at TIMESTAMPTZ,
    needs_reschedule BOOLEAN NOT NULL DEFAULT FALSE,
    reschedule_count SMALLINT NOT NULL DEFAULT 0,
    idempotency_key VARCHAR(80),
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_appointments_check_in_token UNIQUE (check_in_token),
    CONSTRAINT uq_appointments_idempotency UNIQUE (created_by, idempotency_key),
    CONSTRAINT ck_appointments_time_range CHECK (start_at < end_at),
    CONSTRAINT ck_appointments_status CHECK (status IN ('HELD', 'CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION',
        'COMPLETED', 'CANCELLED', 'EXPIRED', 'NO_SHOW', 'NOT_ATTENDED')),
    CONSTRAINT ck_appointments_payment_status CHECK (payment_status = 'PENDING'),
    CONSTRAINT ck_appointments_hold CHECK (status <> 'HELD' OR hold_expires_at IS NOT NULL),
    CONSTRAINT ck_appointments_reschedule_count CHECK (reschedule_count >= 0),
    CONSTRAINT ex_appointments_specialist_overlap EXCLUDE USING gist (
        specialist_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&
    ) WHERE (status IN ('HELD', 'CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION')),
    CONSTRAINT ex_appointments_patient_overlap EXCLUDE USING gist (
        patient_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&
    ) WHERE (status IN ('HELD', 'CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION'))
);

-- One active hold per patient.
CREATE UNIQUE INDEX uq_appointments_patient_hold ON appointments (patient_id) WHERE status = 'HELD';
CREATE INDEX ix_appointments_start_status ON appointments (start_at, status);
CREATE INDEX ix_appointments_patient_start ON appointments (patient_id, start_at);

CREATE TABLE appointment_history (
    id UUID PRIMARY KEY,
    appointment_id UUID NOT NULL,
    from_status VARCHAR(20),
    to_status VARCHAR(20) NOT NULL,
    previous_start_at TIMESTAMPTZ,
    reason TEXT,
    -- Null when the system made the change, such as an expired hold or a no-show.
    actor_id UUID,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_appointment_history_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id)
);

CREATE INDEX ix_appointment_history_appointment ON appointment_history (appointment_id, occurred_at);

CREATE TABLE appointment_settings (
    id SMALLINT PRIMARY KEY,
    hold_minutes INTEGER NOT NULL,
    min_notice_minutes INTEGER NOT NULL,
    booking_horizon_days INTEGER NOT NULL,
    change_deadline_hours INTEGER NOT NULL,
    max_reschedules INTEGER NOT NULL,
    check_in_opens_minutes INTEGER NOT NULL,
    -- Also the moment a missing check-in becomes a no-show.
    check_in_closes_minutes INTEGER NOT NULL,
    updated_by UUID,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_appointment_settings_single_row CHECK (id = 1),
    CONSTRAINT ck_appointment_settings_positive CHECK (hold_minutes > 0 AND booking_horizon_days > 0),
    CONSTRAINT ck_appointment_settings_not_negative CHECK (min_notice_minutes >= 0 AND change_deadline_hours >= 0
        AND max_reschedules >= 0 AND check_in_opens_minutes >= 0 AND check_in_closes_minutes >= 0)
);

INSERT INTO appointment_settings (id, hold_minutes, min_notice_minutes, booking_horizon_days, change_deadline_hours,
                                  max_reschedules, check_in_opens_minutes, check_in_closes_minutes)
VALUES (1, 5, 120, 60, 24, 2, 30, 15);

CREATE TABLE outbox_events (
    id UUID PRIMARY KEY,
    topic VARCHAR(100) NOT NULL,
    event_key VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    attempts INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX ix_outbox_events_unpublished ON outbox_events (created_at) WHERE published_at IS NULL;
