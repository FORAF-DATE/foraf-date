CREATE FUNCTION is_valid_ecuadorian_cedula(document_number text)
RETURNS boolean
LANGUAGE sql
IMMUTABLE
STRICT
AS $$
    SELECT CASE WHEN document_number ~ '^(0[1-9]|1[0-9]|2[0-4]|30)[0-9]{8}$' THEN (
        SELECT (sum(CASE WHEN weighted_digit > 9 THEN weighted_digit - 9
                         ELSE weighted_digit END)
                + substring(document_number FROM 10 FOR 1)::integer) % 10 = 0
        FROM (
            SELECT substring(document_number FROM digit_position FOR 1)::integer
                   * (1 + digit_position % 2) AS weighted_digit
            FROM generate_series(1, 9) AS digits(digit_position)
        ) AS weighted_digits
    ) ELSE false END;
$$;

CREATE TABLE patient_profiles (
    id UUID PRIMARY KEY,
    auth_account_id UUID NOT NULL,
    full_name TEXT NOT NULL,
    identification_number TEXT NOT NULL,
    birth_date DATE NOT NULL,
    whatsapp_number TEXT NOT NULL,
    contact_email TEXT,
    address TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_patient_profiles_auth_account UNIQUE (auth_account_id),
    CONSTRAINT uq_patient_profiles_identification UNIQUE (identification_number),
    CONSTRAINT ck_patient_profiles_full_name CHECK (full_name <> '' AND full_name = btrim(full_name)),
    CONSTRAINT ck_patient_profiles_cedula CHECK (is_valid_ecuadorian_cedula(identification_number)),
    CONSTRAINT ck_patient_profiles_birth_date CHECK (isfinite(birth_date) AND birth_date <= CURRENT_DATE),
    CONSTRAINT ck_patient_profiles_whatsapp CHECK (whatsapp_number ~ '^[+]5939[0-9]{8}$'),
    CONSTRAINT ck_patient_profiles_contact_email CHECK (contact_email ~ '^[^[:space:]@]+@[^[:space:]@]+$')
);

CREATE FUNCTION keep_patient_identification_number()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.identification_number IS DISTINCT FROM OLD.identification_number THEN
        RAISE EXCEPTION 'Patient identification number cannot be changed'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER patient_profiles_identification_immutable
BEFORE UPDATE OF identification_number ON patient_profiles
FOR EACH ROW EXECUTE FUNCTION keep_patient_identification_number();
