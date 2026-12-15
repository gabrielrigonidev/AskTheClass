# AskTheClass

Replays a recorded lecture as if it were live and answers student questions using only what the lecturer has already said, citing the minute it was said.

> Status: milestone 2 of 6 (simulated lecture, no AI yet). See the [roadmap](docs/architecture.md#implementation-roadmap).

## Stack

Java 25, Spring Boot 4.2, Spring Modulith, Spring AI, PostgreSQL with pgvector, Flyway, Testcontainers.

## Running locally

Requirements: JDK 25 and Docker.

```bash
docker compose up -d   # Postgres with pgvector
./mvnw verify          # build and tests (Testcontainers starts its own database)
./mvnw spring-boot:run
```

Then open [`http/lectures.http`](http/lectures.http) in IntelliJ or in VS Code with the REST Client extension: create a lecture, replay the sample captions at 10x and watch the lecture clock move with `GET /lectures/{id}`.

## Documentation

- [Architecture and MVP plan](docs/architecture.md)
- [Architecture decision records](docs/adr/)
