-- Specialties owned by MS-Service-Catalog, seeded with the same ids and names so both services reference them
-- by id. ON CONFLICT (id) keeps the migration idempotent; a name clash under a different id fails loudly.
INSERT INTO specialties (id, name) VALUES
    ('3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e01', 'General Ophthalmology'),
    ('3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02', 'Retina'),
    ('3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e03', 'Glaucoma'),
    ('3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e04', 'Cornea and External Disease'),
    ('3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e05', 'Pediatric Ophthalmology')
ON CONFLICT (id) DO NOTHING;
