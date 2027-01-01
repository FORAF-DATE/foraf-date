CREATE TABLE consultations (
    id UUID PRIMARY KEY,
    appointment_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    specialist_id UUID NOT NULL,
    -- Copied from the appointment when the record is created, so reading it does not depend on other services.
    appointment_start TIMESTAMPTZ NOT NULL,
    service_name VARCHAR(200),
    specialist_name VARCHAR(200),
    status VARCHAR(10) NOT NULL DEFAULT 'DRAFT',
    reason TEXT NOT NULL DEFAULT '',
    diagnosis TEXT NOT NULL DEFAULT '',
    instructions TEXT NOT NULL DEFAULT '',
    private_observations TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    signed_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_consultations_appointment UNIQUE (appointment_id),
    CONSTRAINT ck_consultations_status CHECK (status IN ('DRAFT', 'SIGNED')),
    CONSTRAINT ck_consultations_signed CHECK (status <> 'SIGNED'
        OR (signed_at IS NOT NULL AND reason <> '' AND diagnosis <> ''))
);

CREATE INDEX ix_consultations_patient ON consultations (patient_id, appointment_start DESC);

CREATE TABLE prescription_items (
    id UUID PRIMARY KEY,
    consultation_id UUID NOT NULL REFERENCES consultations (id),
    medication VARCHAR(160) NOT NULL,
    dose VARCHAR(80) NOT NULL,
    frequency VARCHAR(80) NOT NULL,
    duration VARCHAR(80) NOT NULL DEFAULT '',
    position INTEGER NOT NULL
);

CREATE INDEX ix_prescription_items_consultation ON prescription_items (consultation_id, position);

CREATE TABLE addenda (
    id UUID PRIMARY KEY,
    consultation_id UUID NOT NULL REFERENCES consultations (id),
    specialist_id UUID NOT NULL,
    note TEXT NOT NULL,
    visible_to_patient BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ix_addenda_consultation ON addenda (consultation_id, created_at);

CREATE TABLE outbox_events (
    id UUID PRIMARY KEY,
    type VARCHAR(60) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ
);

CREATE INDEX ix_outbox_events_unpublished ON outbox_events (created_at) WHERE published_at IS NULL;

-- A signed record is clinical evidence: nothing in it changes, it is only complemented with addenda.
CREATE FUNCTION reject_signed_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_TABLE_NAME = 'addenda' THEN
        RAISE EXCEPTION 'Addenda cannot be changed';
    ELSIF TG_TABLE_NAME = 'consultations' THEN
        IF OLD.status = 'SIGNED' THEN
            RAISE EXCEPTION 'A signed consultation cannot be changed';
        END IF;
    ELSIF EXISTS (SELECT 1 FROM consultations
                  WHERE status = 'SIGNED' AND id = COALESCE(NEW.consultation_id, OLD.consultation_id)) THEN
        RAISE EXCEPTION 'The prescription of a signed consultation cannot be changed';
    END IF;
    RETURN COALESCE(NEW, OLD);
END $$;

CREATE TRIGGER tr_consultations_signed BEFORE UPDATE OR DELETE ON consultations
    FOR EACH ROW EXECUTE FUNCTION reject_signed_change();
CREATE TRIGGER tr_prescription_items_signed BEFORE INSERT OR UPDATE OR DELETE ON prescription_items
    FOR EACH ROW EXECUTE FUNCTION reject_signed_change();
CREATE TRIGGER tr_addenda_immutable BEFORE UPDATE OR DELETE ON addenda
    FOR EACH ROW EXECUTE FUNCTION reject_signed_change();
