# 0004. Own chunk tables instead of Spring AI's PgVectorStore

- Status: Accepted
- Date: 2026-12-15

## Context

Spring AI ships a `PgVectorStore` with its own table and a generic metadata filter. The core domain rule of AskTheClass is that an answer may only use what the lecturer has already said: every search must filter by lecture and by the position of the lecture clock. That filter, and the indexes that support it, are central enough to want full control over the schema. In addition, chunk text is produced by ingestion while embeddings are produced by retrieval, and ADR 0002 gives every table a single owner.

## Decision

- Ingestion owns `chunk` (text, timestamps, token count) and publishes `ChunkCreated` with the chunk's text and timestamps in the payload.
- Retrieval owns `chunk_embedding` (chunk id, lecture id, timestamps, text, embedding, model), filled from the event payload. Vector search runs on this table with `JdbcClient`, using `embedding <=> :query` and `end_ms <= :upToMs`.
- Neither module reads the other's table.

## Consequences

- The position filter is plain SQL, indexed by `(lecture_id, end_ms)` plus an HNSW index on the embedding.
- Chunk text is stored twice; for lecture transcripts the cost is negligible.
- Changing the embedding model means a new migration for the vector size and a reindex of `chunk_embedding` only.
- Features of `PgVectorStore` that are not used (generic metadata filters, automatic schema creation) are given up.
- Update: search is exact per lecture, with no HNSW index (ADR 0009); the plain SQL filter above is what made that choice possible.
