-- Store small demonstration PDF bytes in PostgreSQL for ephemeral free-tier hosts (e.g. Render).
CREATE TABLE stored_documents (
    storage_key VARCHAR(512) PRIMARY KEY,
    content     BYTEA        NOT NULL,
    size_bytes  BIGINT       NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT chk_stored_documents_size CHECK (size_bytes >= 0)
);
