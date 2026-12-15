# 0001. Everything in Java, no Python service

- Status: Accepted
- Date: 2026-12-15

## Context

AskTheClass applies LLMs and NLP (embeddings, retrieval, summaries) to lecture transcripts. Python has the richest NLP ecosystem, and a common design puts the AI part in a Python service next to a Java backend. The project's goal is backend engineering with applied AI, and the MVP needs embeddings, vector search, chat completion and token counting, all of which have mature Java options (Spring AI, pgvector over JDBC, JTokkit).

## Decision

The runtime is a single Java application. There is no Python service in the MVP. Sentence splitting uses the JDK's `BreakIterator`, token counting uses JTokkit, and model calls go through Spring AI.

## Consequences

- One build, one deployable, one language to test and debug.
- Classic NLP techniques that only exist in Python are out of reach at runtime; if one becomes necessary, it needs a new ADR.
- Python is still used for offline exploration in notebooks (ADR 0007), outside the runtime.
