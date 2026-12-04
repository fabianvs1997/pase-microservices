-- Sin FK a conductores: viven en driver-service. driver_name es una foto del momento de la asignación.
CREATE TABLE orders (
    id          UUID         PRIMARY KEY,
    origin      VARCHAR(200) NOT NULL,
    destination VARCHAR(200) NOT NULL,
    status      VARCHAR(20)  NOT NULL,
    driver_id   UUID,
    driver_name VARCHAR(150),
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    -- Versión para el bloqueo optimista (@Version en Order): evita que dos actualizaciones simultáneas se pisen.
    version     BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_orders_status CHECK (status IN ('CREATED', 'IN_TRANSIT', 'DELIVERED', 'CANCELLED'))
);

CREATE INDEX idx_orders_status ON orders (status);
CREATE INDEX idx_orders_created_at ON orders (created_at);
