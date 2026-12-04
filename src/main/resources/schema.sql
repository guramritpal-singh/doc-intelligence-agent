CREATE TABLE IF NOT EXISTS documents (
    id           UUID PRIMARY KEY,
    filename     TEXT        NOT NULL,
    content_type TEXT,
    size_bytes   BIGINT,
    chunk_count  INT         NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
