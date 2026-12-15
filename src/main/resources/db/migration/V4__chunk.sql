-- Owned by the ingestion module. Embeddings live in retrieval's own table (ADR 0004).
CREATE TABLE chunk
(
    id          uuid        PRIMARY KEY,
    lecture_id  uuid        NOT NULL,
    seq         int         NOT NULL CHECK (seq >= 0),
    start_ms    bigint      NOT NULL CHECK (start_ms >= 0),
    end_ms      bigint      NOT NULL,
    text        text        NOT NULL,
    token_count int         NOT NULL CHECK (token_count > 0),
    created_at  timestamptz NOT NULL DEFAULT now(),
    CHECK (end_ms >= start_ms),
    UNIQUE (lecture_id, seq)
);
