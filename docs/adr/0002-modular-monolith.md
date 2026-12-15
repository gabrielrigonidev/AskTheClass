# 0002. Modular monolith with Spring Modulith

- Status: Accepted
- Date: 2026-12-15

## Context

The domain splits naturally into lecture lifecycle, replay simulation, ingestion, retrieval, summaries and questions. Microservices would make those boundaries explicit but add network calls, deployment and data consistency work that a one-person MVP does not need. A plain layered monolith tends to let those boundaries erode.

## Decision

Build a single Spring Boot application organized as business modules (`lecture`, `simulator`, `ingestion`, `retrieval`, `summary`, `qa`, `shared`). Each module exposes a small public API at its package root and hides the rest in `internal`. Spring Modulith verifies the boundaries in `ModularityTest`, and modules communicate through their APIs or application events. Each table has exactly one owning module.

## Consequences

- A boundary violation fails the build instead of being caught in review.
- Modules can later be extracted into services along boundaries that are already enforced.
- Some data is duplicated to respect ownership (for example, chunk text is stored by both ingestion and retrieval, see ADR 0004).
