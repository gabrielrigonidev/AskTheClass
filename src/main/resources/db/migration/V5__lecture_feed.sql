-- Who sends the transcript of a live lecture: the simulator replaying a caption file
-- (REPLAY) or an external client posting segments (EXTERNAL). Set when the lecture
-- starts, so a lecture has a single writer.
ALTER TABLE lecture
    ADD COLUMN feed text CHECK (feed IN ('REPLAY', 'EXTERNAL'));

-- Lectures started before this column existed have an unknown feed. EXTERNAL lets one
-- left LIVE be finished through the API.
UPDATE lecture SET feed = 'EXTERNAL' WHERE status <> 'CREATED';

ALTER TABLE lecture
    ADD CONSTRAINT lecture_feed_set_when_started CHECK (status = 'CREATED' OR feed IS NOT NULL);
