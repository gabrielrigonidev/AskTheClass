CREATE TABLE lecture (
    id          uuid        PRIMARY KEY,
    title       text        NOT NULL,
    source_url  text,
    status      text        NOT NULL DEFAULT 'CREATED'
                            CHECK (status IN ('CREATED', 'LIVE', 'FINISHED')),
    position_ms bigint      NOT NULL DEFAULT 0 CHECK (position_ms >= 0),
    created_at  timestamptz NOT NULL DEFAULT now(),
    started_at  timestamptz,
    finished_at timestamptz
);
