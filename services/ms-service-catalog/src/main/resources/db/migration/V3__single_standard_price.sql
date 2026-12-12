-- The foundation charges one estimated price for every service. It lives in a single row, seeded with the most
-- frequent price already in the catalog (0.00 when the catalog is empty), and each change is kept in a history.
CREATE TABLE catalog_standard_price (
    id SMALLINT PRIMARY KEY DEFAULT 1,
    price NUMERIC(10, 2) NOT NULL,
    updated_by VARCHAR(100) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_catalog_standard_price_single_row CHECK (id = 1),
    CONSTRAINT ck_catalog_standard_price_price CHECK (price >= 0),
    CONSTRAINT ck_catalog_standard_price_updated_by CHECK (updated_by <> '')
);

INSERT INTO catalog_standard_price (id, price, updated_by)
SELECT 1,
       COALESCE((SELECT price FROM ophthalmic_services GROUP BY price ORDER BY count(*) DESC, price DESC LIMIT 1), 0.00),
       'system';

CREATE TABLE catalog_price_history (
    id UUID PRIMARY KEY,
    previous_price NUMERIC(10, 2) NOT NULL,
    new_price NUMERIC(10, 2) NOT NULL,
    performed_by VARCHAR(100) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_catalog_price_history_performed_by CHECK (performed_by <> '')
);

CREATE INDEX ix_catalog_price_history_occurred ON catalog_price_history (occurred_at DESC);

ALTER TABLE ophthalmic_services DROP CONSTRAINT ck_ophthalmic_services_price;
ALTER TABLE ophthalmic_services DROP COLUMN price;
