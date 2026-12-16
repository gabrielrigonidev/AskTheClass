# 0009. Exact vector search per lecture, no HNSW index

- Status: Accepted
- Date: 2026-12-15

## Context

Every search filters by lecture and by the lecture clock (`lecture_id = :id AND end_ms <= :upToMs`). An HNSW index over all lectures is approximate and applies that filter after the index scan: it visits about 40 nearest neighbours overall (`hnsw.ef_search`) and then drops those of other lectures or said too late, so with several lectures stored it can return fewer than `k` chunks, or none. The integration tests already store many lectures in one database. A lecture, on the other hand, is small: at about 250 tokens per chunk, a one-hour lecture makes 50 to 100 chunks.

## Decision

`ChunkSearch` computes the distance from the question to every chunk of the lecture that ended by the question's position and keeps the nearest `k`. The `(lecture_id, end_ms)` index selects those chunks; there is no HNSW index on `chunk_embedding.embedding`.

## Consequences

- Results are exact and deterministic: the evaluation of milestone 6 measures chunking and prompts, not index noise.
- The cost grows with the size of one lecture, not with the number of lectures stored.
- A search across many lectures (V2 or later) would need an approximate index again: HNSW with pgvector's iterative index scans (`hnsw.iterative_scan`) keeps returning rows until `k` pass the filter.
