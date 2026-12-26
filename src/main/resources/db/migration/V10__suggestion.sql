-- Owned by the suggestion module. A round looks at one window of the lecture (3 minutes by
-- default) and asks the model for questions a student could ask the lecturer about it.
CREATE TABLE suggestion_round
(
    lecture_id        uuid        NOT NULL,
    round_index       int         NOT NULL CHECK (round_index >= 0),
    start_ms          bigint      NOT NULL CHECK (start_ms >= 0),
    end_ms            bigint      NOT NULL CHECK (end_ms > start_ms),
    -- Empty for a window with no speech, or when the model call failed.
    model             text,
    prompt_tokens     int,
    completion_tokens int,
    created_at        timestamptz NOT NULL DEFAULT now(),
    -- The insert claims the window: an event delivered twice never asks the model twice.
    PRIMARY KEY (lecture_id, round_index)
);

CREATE TABLE suggested_question
(
    id          uuid        PRIMARY KEY,
    lecture_id  uuid        NOT NULL,
    round_index int         NOT NULL,
    kind        text        NOT NULL CHECK (kind IN ('CLARIFY', 'DEEPER', 'EXAMPLE', 'CONNECT')),
    text        text        NOT NULL,
    -- The span of the transcript that prompted the question, and what was said in it.
    start_ms    bigint      NOT NULL CHECK (start_ms >= 0),
    end_ms      bigint      NOT NULL CHECK (end_ms >= start_ms),
    quote       text        NOT NULL,
    -- Compared with later questions of the lecture, to drop repeats.
    embedding   vector(${embedding_dimensions}) NOT NULL,
    feedback    text        CHECK (feedback IN ('USEFUL', 'NOT_USEFUL', 'DISMISSED')),
    created_at  timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (lecture_id, round_index) REFERENCES suggestion_round (lecture_id, round_index)
);

CREATE INDEX suggested_question_lecture_idx ON suggested_question (lecture_id, created_at);
