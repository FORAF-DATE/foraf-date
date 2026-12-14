-- Initial services the foundation offers. Rows that already exist with the same code or name stay untouched.
INSERT INTO ophthalmic_services (id, specialty_id, code, name, duration_minutes, created_by)
SELECT gen_random_uuid(), specialty.id, seed.code, seed.name, seed.duration_minutes, 'system'
FROM (VALUES
    ('GEN-CONSULT', 'Consulta general', 'GENERAL', 30),
    ('GEN-REFRACTION', 'Medida de la vista (lentes)', 'GENERAL', 30),
    ('GEN-CATARACT', 'Evaluación de catarata', 'GENERAL', 30),
    ('COR-RED-EYE', 'Ojo rojo o conjuntivitis', 'CORNEA', 20),
    ('COR-DRY-EYE', 'Ojo seco', 'CORNEA', 30),
    ('COR-KERATOCONUS', 'Queratocono', 'CORNEA', 45),
    ('GLA-CONTROL', 'Control de glaucoma', 'GLAUCOMA', 30),
    ('RET-EXAM', 'Examen de retina', 'RETINA', 45),
    ('RET-DIABETIC', 'Retinopatía diabética', 'RETINA', 45),
    ('PED-CHECKUP', 'Control visual infantil', 'PEDIATRIC', 30),
    ('PED-STRABISMUS', 'Estrabismo u ojo perezoso', 'PEDIATRIC', 45)
) AS seed (code, name, specialty_code, duration_minutes)
JOIN specialties specialty ON specialty.code = seed.specialty_code
ON CONFLICT DO NOTHING;
