# 0003. Spring in-memory events in the MVP, no Kafka

- Status: Accepted
- Date: 2026-12-15

## Context

Ingestion must not wait for slow model calls: embedding a chunk and summarizing a block happen after the chunk is stored. That calls for asynchronous events between modules. A broker such as Kafka would provide durability and replay, but the MVP is one process and a broker adds infrastructure to run and test.

## Decision

Use Spring application events with Spring Modulith's `@ApplicationModuleListener` (asynchronous, transactional). The JDBC event publication registry (`spring-modulith-starter-jdbc`) records each publication and marks it complete when its listener succeeds, so events that were not processed are not lost.

## Consequences

- No broker to run; events are tested in process with Modulith's `Scenario`.
- Listeners must be idempotent, because an incomplete publication can be redelivered.
- Spring Modulith can externalize the same events to Kafka later without changing the publishers.
- Update: listeners that call a model (`ChunkIndexer`, `BlockSummaryTrigger`) use `@ApplicationModuleListener(propagation = NOT_SUPPORTED)`: still asynchronous and tracked by the registry, but with no transaction, so a slow model never holds a database connection (the rule of ADR 0011). Their writes are single statements or a short transaction of their own.
- Update: completed publications are deleted (`spring.modulith.events.completion-mode: delete`). `ChunkCreated` carries the chunk text, so the default, which only marks publications complete, would grow the table by every chunk of every lecture. Incomplete publications stay for redelivery.
