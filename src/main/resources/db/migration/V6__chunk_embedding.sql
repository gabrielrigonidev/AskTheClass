-- Owned by the retrieval module and filled from the ChunkCreated payload (ADR 0004).
-- The vector size comes from asktheclass.ai.embedding-dimensions.
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE chunk_embedding
(
    chunk_id   uuid                            PRIMARY KEY,
    lecture_id uuid                            NOT NULL,
    start_ms   bigint                          NOT NULL CHECK (start_ms >= 0),
    end_ms     bigint                          NOT NULL,
    text       text                            NOT NULL,
    embedding  vector(${embedding_dimensions}) NOT NULL,
    model      text                            NOT NULL,
    created_at timestamptz                     NOT NULL DEFAULT now(),
    CHECK (end_ms >= start_ms)
);

-- Search is exact and per lecture (ADR 0009): this index selects the chunks of one lecture
-- that the lecture clock has passed, and their distances are computed one by one.
CREATE INDEX chunk_embedding_lecture_end_idx ON chunk_embedding (lecture_id, end_ms);
