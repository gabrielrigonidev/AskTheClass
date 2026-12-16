# 0005. Caption files simulate the live lecture

- Status: Accepted
- Date: 2026-12-15

## Context

The product is meant for live lectures, but live audio needs speech-to-text, which costs money and adds latency and failure modes unrelated to the core problem (answering only from what has been said). Recorded lectures with `.vtt` captions are available from open courses.

## Decision

The `simulator` module replays a `.vtt` file at a configurable speed and feeds each cue to ingestion at the cue's end time, through the same entry point real audio would use (`SegmentIngestionService.ingest`, also exposed as `POST /lectures/{id}/segments`). Waiting between cues goes through a `ReplayPacer`, so tests replay a whole file instantly.

## Consequences

- Real-time behavior (the lecture clock, asynchronous indexing, block summaries) is exercised without transcription cost.
- Speeds such as 10x make a one-hour lecture a six-minute demo.
- Caption quality matters: YouTube auto-captions repeat lines across cues and need de-duplication; human captions do not.
- Live audio plugs into the same ingestion with the `EXTERNAL` feed; milestone 7 brings it forward (ADR 0012). The replay stays for tests, the evaluation and demos without audio.
