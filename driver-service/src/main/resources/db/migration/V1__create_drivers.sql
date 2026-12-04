CREATE TABLE drivers (
    id             UUID         PRIMARY KEY,
    name           VARCHAR(150) NOT NULL,
    license_number VARCHAR(30)  NOT NULL,
    active         BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_drivers_license_number UNIQUE (license_number)
);

CREATE INDEX idx_drivers_active ON drivers (active);
