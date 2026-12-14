-- The catalog services a specialist chose to attend. No rows means every service of their specialties.
-- service_id belongs to MS-ServiceCatalog, so there is no foreign key for it.
CREATE TABLE specialist_services (
    specialist_id UUID NOT NULL,
    service_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (specialist_id, service_id),
    CONSTRAINT fk_specialist_services_specialist FOREIGN KEY (specialist_id)
        REFERENCES specialists (id) ON DELETE CASCADE
);
