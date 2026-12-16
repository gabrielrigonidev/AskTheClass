-- Owned by the summary module: one summary per block of the lecture (10 minutes by default).
CREATE TABLE block_summary
(
    id                uuid        PRIMARY KEY,
    lecture_id        uuid        NOT NULL,
    block_index       int         NOT NULL CHECK (block_index >= 0),
    start_ms          bigint      NOT NULL CHECK (start_ms >= 0),
    end_ms            bigint      NOT NULL CHECK (end_ms > start_ms),
    summary           text        NOT NULL,
    model             text        NOT NULL,
    prompt_tokens     int,
    completion_tokens int,
    created_at        timestamptz NOT NULL DEFAULT now(),
    -- An event delivered twice never creates a second summary of the same block.
    UNIQUE (lecture_id, block_index)
);
