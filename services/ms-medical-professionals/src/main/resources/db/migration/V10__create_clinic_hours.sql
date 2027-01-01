-- The opening and closing time of the clinic, set by the administrator. A single row.
CREATE TABLE clinic_hours (
    id       SMALLINT PRIMARY KEY CHECK (id = 1),
    opening  TIME NOT NULL,
    closing  TIME NOT NULL,
    CHECK (opening < closing)
);
INSERT INTO clinic_hours (id, opening, closing) VALUES (1, '08:00', '15:00');
