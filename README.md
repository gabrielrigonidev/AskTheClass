# AskTheClass

Replays a recorded lecture as if it were live and answers student questions using only what the lecturer has already said, citing the minute it was said.

> Status: milestone 1 of 6 (project skeleton). See the [roadmap](docs/architecture.md#implementation-roadmap).

## Stack

Java 25, Spring Boot 4.2, Spring Modulith, Spring AI, PostgreSQL with pgvector, Flyway, Testcontainers.

## Running locally

Requirements: JDK 25 and Docker.

```bash
docker compose up -d   # Postgres with pgvector
./mvnw verify          # build and tests (Testcontainers starts its own database)
./mvnw spring-boot:run
```

## Documentation

- [Architecture and MVP plan](docs/architecture.md)
- [Architecture decision records](docs/adr/)
