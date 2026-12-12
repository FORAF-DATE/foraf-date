-- Base ophthalmic specialties. The ids are fixed so other microservices can reference them by id.
INSERT INTO specialties (id, code, name, description) VALUES
    ('3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e01', 'GENERAL', 'General Ophthalmology',
     'Comprehensive eye examinations and primary eye care'),
    ('3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02', 'RETINA', 'Retina',
     'Diagnosis and treatment of retinal and vitreous conditions'),
    ('3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e03', 'GLAUCOMA', 'Glaucoma',
     'Diagnosis and management of glaucoma and intraocular pressure'),
    ('3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e04', 'CORNEA', 'Cornea and External Disease',
     'Corneal, anterior segment and external eye conditions'),
    ('3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e05', 'PEDIATRIC', 'Pediatric Ophthalmology',
     'Eye care for children, including strabismus and amblyopia');
