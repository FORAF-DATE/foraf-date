-- MS-Service-Catalog owns the specialties. This service keeps only their ids and validates them against the
-- catalog, so the local copy and the foreign key that pointed at it are removed.
ALTER TABLE specialist_specialties DROP CONSTRAINT fk_specialist_specialties_specialty;
DROP TABLE specialties;
