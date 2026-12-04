-- Sin FK a órdenes: viven en order-service. Solo metadatos; los bytes están en disco bajo storage_key.
CREATE TABLE attachments (
    id           UUID         PRIMARY KEY,
    order_id     UUID         NOT NULL,
    kind         VARCHAR(20)  NOT NULL,
    file_name    VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size         BIGINT       NOT NULL,
    storage_key  VARCHAR(500) NOT NULL,
    uploaded_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_attachments_kind CHECK (kind IN ('DOCUMENT', 'IMAGE')),
    CONSTRAINT ck_attachments_size CHECK (size >= 0),
    CONSTRAINT uk_attachments_storage_key UNIQUE (storage_key)
);

-- El listado filtra por orden y ordena por fecha de subida.
CREATE INDEX idx_attachments_order_id_uploaded_at ON attachments (order_id, uploaded_at);
