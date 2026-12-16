-- Owned by the qa module. The question embedding and token counts are kept from the MVP on,
-- for question clustering and the cost report in V2.
CREATE TABLE question
(
    id                uuid        PRIMARY KEY,
    lecture_id        uuid        NOT NULL,
    student_id        text        NOT NULL,
    asked_at_ms       bigint      NOT NULL CHECK (asked_at_ms >= 0),
    text              text        NOT NULL,
    embedding         vector(${embedding_dimensions}),
    status            text        NOT NULL CHECK (status IN ('PENDING', 'ANSWERED', 'NOT_COVERED', 'FAILED')),
    answer            text,
    -- jsonb rather than uuid[]: a citation of recent speech has a time range but no chunk id.
    citations         jsonb       NOT NULL DEFAULT '[]',
    model             text,
    prompt_tokens     int,
    completion_tokens int,
    created_at        timestamptz NOT NULL DEFAULT now(),
    answered_at       timestamptz
);

CREATE INDEX question_lecture_created_idx ON question (lecture_id, created_at);
