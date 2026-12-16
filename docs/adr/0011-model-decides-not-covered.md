# 0011. The chat model decides "not covered yet"; the distance threshold only pre-filters

- Status: Accepted
- Date: 2026-12-16

## Context

ADR 0006 answered "not covered yet" when no candidate was within `max-distance`, without calling the chat model. Measured on the MIT lecture with `text-embedding-3-small` (30 questions with the answer span annotated, 8 off-topic ones), the median distance of the nearest chunk was:

| Situation | Median distance of the nearest chunk |
| --- | --- |
| Question already answered by the lecture (the right span) | 0.44 |
| Same question, asked 2 minutes before the answer | 0.52 |
| Off-topic, but near the subject of the course | 0.61 |
| Far off-topic | 0.89 |

The ranges overlap: a question about something the lecturer will say in two minutes is still close to what was said about the same subject before it. No threshold separates "covered" from "not covered yet" without dropping answerable questions.

## Decision

- `asktheclass.retrieval.max-distance` (0.75) is a pre-filter: with no candidate within it, the answer is the fixed "not covered yet" message and the chat model is not called. At 0.75, 97% of the answerable questions keep a candidate and far off-topic questions are dropped.
- Otherwise the chat model decides. The prompt tells it to reply with exactly `NOT_COVERED` when the spans do not answer the question; the application never streams the marker and shows its own "not covered yet" message instead.
- Both cases are stored with status `NOT_COVERED`, so the evaluation can tell them apart by whether the model was called (token counts).
- No database transaction is open while a model is called: the question is stored, the answer is generated, then the outcome is stored, each in its own short statement.

## Consequences

- Questions near the subject but not answered yet get "not covered yet" instead of an answer built from loosely related spans.
- Far off-topic questions still cost no chat call, and their handling stays deterministic in tests.
- Near questions cost one chat call even when the answer is "not covered yet".
- The marker is a convention the model can break (for example, explaining before giving it). The evaluation of milestone 6 measures how often that happens.
