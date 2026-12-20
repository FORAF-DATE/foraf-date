-- Staff passwords now live in the directory. Staff rows are only identity links, so they keep no hash.
ALTER TABLE users ALTER COLUMN password_hash DROP NOT NULL;

UPDATE users SET password_hash = NULL WHERE role <> 'PATIENT';

ALTER TABLE users
    ADD CONSTRAINT users_patient_password_required CHECK (role <> 'PATIENT' OR password_hash IS NOT NULL);
