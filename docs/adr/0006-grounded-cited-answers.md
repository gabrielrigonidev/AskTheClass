# 0006. Answers only from retrieved spans, with mandatory citations

- Status: Accepted, amended by ADR 0011
- Date: 2026-12-15

## Context

A student asking a question mid-lecture needs an answer consistent with what the lecturer said, not the model's general knowledge, and needs to be able to check it. LLMs answer confidently even without support in the context.

## Decision

- The prompt contains only the retrieved candidates, numbered `[C1]`, `[C2]`, and instructs the model to answer from them, cite them by id and say when the lecture has not covered the subject yet.
- `CitationResolver` maps each cited id to its time range and drops ids that were not in the prompt.
- When no candidate is within `max-distance`, the answer is a fixed "not covered yet" message and the chat model is not called. When there are candidates, the model decides whether they answer the question (ADR 0011).

## Consequences

- Every answer links back to the minute of the lecture it relies on, so the student can verify it.
- Hallucinated citations are filtered out mechanically.
- Questions the lecture has not covered get no answer from general knowledge, by design.
- The quality of answers depends on retrieval quality, which is measured by the evaluation set.
