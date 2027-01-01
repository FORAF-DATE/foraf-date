-- When the clinic closes, as MS-MedicalProfessionals last announced it: whoever is still waiting then is not attended.
ALTER TABLE appointment_settings ADD COLUMN clinic_closes_at TIME NOT NULL DEFAULT '15:00';
