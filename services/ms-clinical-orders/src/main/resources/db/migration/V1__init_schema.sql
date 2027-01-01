CREATE TABLE clinical_orders (
    id                UUID PRIMARY KEY,
    appointment_id    UUID          NOT NULL,
    patient_id        UUID          NOT NULL,
    patient_name      VARCHAR(160)  NOT NULL,
    specialist_id     UUID          NOT NULL,
    specialist_name   VARCHAR(160)  NOT NULL,
    order_type        VARCHAR(16)   NOT NULL CHECK (order_type IN ('EXAM', 'REFERRAL')),
    exam_code         VARCHAR(32),
    description       VARCHAR(2000) NOT NULL,
    status            VARCHAR(16)   NOT NULL CHECK (status IN ('ISSUED', 'UPLOADED', 'RETURNED', 'REVIEWED', 'CANCELLED')),
    verification_code VARCHAR(40)   NOT NULL UNIQUE,
    pdf_s3_key        VARCHAR(255),
    idempotency_key   VARCHAR(64)   NOT NULL,
    return_reason     VARCHAR(500),
    cancel_reason     VARCHAR(500),
    cancelled_by      UUID,
    reviewed_by       UUID,
    reviewed_at       TIMESTAMPTZ,
    version           BIGINT        NOT NULL,
    created_at        TIMESTAMPTZ   NOT NULL,
    updated_at        TIMESTAMPTZ   NOT NULL,
    CHECK (order_type <> 'EXAM' OR exam_code IS NOT NULL),
    UNIQUE (specialist_id, idempotency_key)
);
CREATE INDEX clinical_orders_patient ON clinical_orders (patient_id, created_at DESC);
CREATE INDEX clinical_orders_appointment ON clinical_orders (appointment_id);

CREATE TABLE order_files (
    id           UUID PRIMARY KEY,
    order_id     UUID         NOT NULL REFERENCES clinical_orders (id),
    s3_key       VARCHAR(255) NOT NULL UNIQUE,
    file_name    VARCHAR(160) NOT NULL,
    content_type VARCHAR(40)  NOT NULL,
    size_bytes   BIGINT       NOT NULL CHECK (size_bytes BETWEEN 1 AND 10485760),
    created_at   TIMESTAMPTZ  NOT NULL,
    confirmed_at TIMESTAMPTZ
);
CREATE INDEX order_files_order ON order_files (order_id);

CREATE TABLE patient_appointments (
    appointment_id UUID PRIMARY KEY,
    patient_id     UUID        NOT NULL,
    specialist_id  UUID        NOT NULL,
    start_at       TIMESTAMPTZ NOT NULL,
    active         BOOLEAN     NOT NULL,
    occurred_at    TIMESTAMPTZ NOT NULL
);
CREATE INDEX patient_appointments_specialist ON patient_appointments (specialist_id, patient_id) WHERE active;

CREATE TABLE outbox_events (
    id           UUID PRIMARY KEY,
    type         VARCHAR(40) NOT NULL,
    payload      JSONB       NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    published_at TIMESTAMPTZ
);
CREATE INDEX outbox_events_pending ON outbox_events (created_at) WHERE published_at IS NULL;
