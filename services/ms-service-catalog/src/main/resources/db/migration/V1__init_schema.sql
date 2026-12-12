CREATE TABLE specialties (
    id UUID PRIMARY KEY,
    code VARCHAR(30) NOT NULL,
    name VARCHAR(100) NOT NULL,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_specialties_code UNIQUE (code),
    CONSTRAINT uq_specialties_name UNIQUE (name),
    CONSTRAINT ck_specialties_code CHECK (code <> '' AND code = btrim(code)),
    CONSTRAINT ck_specialties_name CHECK (name <> '' AND name = btrim(name))
);

CREATE TABLE ophthalmic_services (
    id UUID PRIMARY KEY,
    specialty_id UUID NOT NULL,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description TEXT,
    duration_minutes INTEGER NOT NULL,
    price NUMERIC(10, 2) NOT NULL,
    requires_preparation BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ophthalmic_services_code UNIQUE (code),
    CONSTRAINT uq_ophthalmic_services_name UNIQUE (name),
    CONSTRAINT fk_ophthalmic_services_specialty FOREIGN KEY (specialty_id)
        REFERENCES specialties (id) ON DELETE RESTRICT,
    CONSTRAINT ck_ophthalmic_services_code CHECK (code <> '' AND code = btrim(code)),
    CONSTRAINT ck_ophthalmic_services_name CHECK (name <> '' AND name = btrim(name)),
    CONSTRAINT ck_ophthalmic_services_duration CHECK (duration_minutes > 0),
    CONSTRAINT ck_ophthalmic_services_price CHECK (price >= 0),
    CONSTRAINT ck_ophthalmic_services_created_by CHECK (created_by <> '')
);

CREATE INDEX ix_ophthalmic_services_specialty ON ophthalmic_services (specialty_id);
CREATE INDEX ix_ophthalmic_services_active ON ophthalmic_services (active);

CREATE TABLE service_compatible_specialties (
    service_id UUID NOT NULL,
    specialty_id UUID NOT NULL,
    PRIMARY KEY (service_id, specialty_id),
    CONSTRAINT fk_service_compatible_specialties_service FOREIGN KEY (service_id)
        REFERENCES ophthalmic_services (id) ON DELETE CASCADE,
    CONSTRAINT fk_service_compatible_specialties_specialty FOREIGN KEY (specialty_id)
        REFERENCES specialties (id) ON DELETE RESTRICT
);

CREATE INDEX ix_service_compatible_specialties_specialty ON service_compatible_specialties (specialty_id);

CREATE TABLE service_audit_log (
    id UUID PRIMARY KEY,
    service_id UUID NOT NULL,
    action VARCHAR(30) NOT NULL,
    previous_state JSONB,
    new_state JSONB NOT NULL,
    performed_by VARCHAR(100) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_service_audit_log_service FOREIGN KEY (service_id)
        REFERENCES ophthalmic_services (id) ON DELETE RESTRICT,
    CONSTRAINT ck_service_audit_log_action
        CHECK (action IN ('CREATED', 'UPDATED', 'ACTIVATED', 'DEACTIVATED', 'PRICE_CHANGED')),
    CONSTRAINT ck_service_audit_log_performed_by CHECK (performed_by <> '')
);

CREATE INDEX ix_service_audit_log_service_occurred ON service_audit_log (service_id, occurred_at DESC);
