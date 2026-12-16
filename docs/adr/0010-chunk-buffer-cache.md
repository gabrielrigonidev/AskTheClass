# 0010. The chunker keeps the open chunk in memory as a cache

- Status: Accepted
- Date: 2026-12-16

## Context

The chunker turns segments into sentences and sentences into chunks of about 250 tokens, with one sentence of overlap. Between two segments it holds state: the unfinished sentence, the sentences of the open chunk and the overlap taken from the last closed chunk. That state is a deterministic function of the segments stored so far, which are the source of truth.

Kept only in memory, the state falls out of step with the database when a transaction rolls back after the chunker took its segment, and it is lost on a restart. There are three ways to hold it:

1. Rebuild it from all stored segments of the lecture on every segment. No state in memory, but the work is quadratic over a lecture.
2. Rebuild it from the segments since the last closed chunk. A chunk can end in the middle of a segment, and the overlap sentence needs its original timestamps, so this needs a stored resume point (segment, character offset, overlap timing): a schema change and a second assembly path to keep correct.
3. Keep it in memory as a cache, check it against the stored segments under the lecture lock and rebuild it (option 1, once) when it does not match.

Measured on the MIT lecture in the dataset (1,820 segments, 250-token chunks): one full replay takes about 37 ms, and the cache adds about 0.02 ms per segment. Option 1 replays a growing prefix on every segment: about 22.6 s of CPU and 1.66 million segment rows read per lecture, roughly 600 times the work.

## Decision

Option 3. `Chunker` keeps one `ChunkAssembler` per live lecture with the number of segments it has taken. Every call, made under the lecture row lock, compares that number with the stored segment count; on a mismatch it replays the stored segments into a new assembler and drops the chunks it closes, which are already stored.

## Consequences

- The database stays the source of truth: the cache can always be thrown away and rebuilt, and the recovery path is the same assembly code as the normal path.
- Normal ingestion costs one count query and the assembly of one segment.
- The recovery path is tested on purpose (`ChunkerRecoveryTest`: a rolled-back segment and a lost buffer), since it rarely runs otherwise.
- Changing the chunking settings while a lecture is live is not supported: a rebuild with other settings would close different chunks. The rebuild logs a warning when its chunk count differs from the stored one.
- With more than one application instance, each would hold its own cache. The lecture lock still keeps them correct, because a stale cache fails the count check and is rebuilt.
