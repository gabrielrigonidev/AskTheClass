-- Owned by the ingestion module. No foreign key to lecture: tables of different modules
-- are not coupled at the database level.
CREATE TABLE transcript_segment
(
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    lecture_id uuid   NOT NULL,
    start_ms   bigint NOT NULL CHECK (start_ms >= 0),
    end_ms     bigint NOT NULL,
    text       text   NOT NULL,
    CHECK (end_ms >= start_ms)
);

CREATE INDEX transcript_segment_lecture_end_idx ON transcript_segment (lecture_id, end_ms);
