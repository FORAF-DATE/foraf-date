CREATE TABLE specialties (
    id UUID PRIMARY KEY,
    name TEXT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_specialties_name UNIQUE (name),
    CONSTRAINT ck_specialties_name CHECK (name <> '' AND name = btrim(name))
);

CREATE TABLE specialists (
    id UUID PRIMARY KEY,
    auth_user_id UUID NOT NULL,
    full_name TEXT NOT NULL,
    professional_license_number TEXT NOT NULL,
    contact_email TEXT,
    status TEXT NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_specialists_auth_user UNIQUE (auth_user_id),
    CONSTRAINT uq_specialists_license UNIQUE (professional_license_number),
    CONSTRAINT ck_specialists_full_name CHECK (full_name <> '' AND full_name = btrim(full_name)),
    CONSTRAINT ck_specialists_license CHECK (professional_license_number <> '' AND professional_license_number = btrim(professional_license_number)),
    CONSTRAINT ck_specialists_contact_email CHECK (contact_email ~ '^[^[:space:]@]+@[^[:space:]@]+$'),
    CONSTRAINT ck_specialists_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX ix_specialists_status ON specialists (status);

CREATE TABLE specialist_specialties (
    specialist_id UUID NOT NULL,
    specialty_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (specialist_id, specialty_id),
    CONSTRAINT fk_specialist_specialties_specialist FOREIGN KEY (specialist_id)
        REFERENCES specialists (id) ON DELETE CASCADE,
    CONSTRAINT fk_specialist_specialties_specialty FOREIGN KEY (specialty_id)
        REFERENCES specialties (id) ON DELETE RESTRICT
);

CREATE INDEX ix_specialist_specialties_specialty ON specialist_specialties (specialty_id);

CREATE TABLE weekly_schedules (
    id UUID PRIMARY KEY,
    specialist_id UUID NOT NULL,
    day_of_week SMALLINT NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_weekly_schedules_specialist FOREIGN KEY (specialist_id)
        REFERENCES specialists (id) ON DELETE CASCADE,
    CONSTRAINT uq_weekly_schedules_slot UNIQUE (specialist_id, day_of_week, start_time),
    CONSTRAINT ck_weekly_schedules_day CHECK (day_of_week BETWEEN 1 AND 7),
    CONSTRAINT ck_weekly_schedules_time_range CHECK (start_time < end_time)
);

CREATE TABLE schedule_blocks (
    id UUID PRIMARY KEY,
    specialist_id UUID NOT NULL,
    block_type TEXT NOT NULL,
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,
    reason TEXT,
    status TEXT NOT NULL DEFAULT 'ACTIVE',
    created_by UUID NOT NULL,
    released_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    block_range TSTZRANGE GENERATED ALWAYS AS (tstzrange(start_at, end_at, '[)')) STORED,
    CONSTRAINT fk_schedule_blocks_specialist FOREIGN KEY (specialist_id)
        REFERENCES specialists (id) ON DELETE CASCADE,
    CONSTRAINT ck_schedule_blocks_type CHECK (block_type IN ('SURGERY', 'ABSENCE', 'TRAINING', 'OTHER')),
    CONSTRAINT ck_schedule_blocks_status CHECK (status IN ('ACTIVE', 'RELEASED')),
    CONSTRAINT ck_schedule_blocks_time_range CHECK (start_at < end_at),
    CONSTRAINT ck_schedule_blocks_released CHECK ((status = 'RELEASED') = (released_at IS NOT NULL))
);

CREATE INDEX ix_schedule_blocks_specialist_start ON schedule_blocks (specialist_id, start_at);
