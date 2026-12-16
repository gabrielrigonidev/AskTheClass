-- Optional context given when a lecture is created: what it is about and its technical terms.
-- The glossary helps the transcription spell those terms; the topic frames the block summaries.
ALTER TABLE lecture
    ADD COLUMN topic    text,
    ADD COLUMN glossary text[] NOT NULL DEFAULT '{}';
