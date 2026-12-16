# AskTheClass

[![CI](https://github.com/gabrielrigonidev/AskTheClass/actions/workflows/ci.yml/badge.svg)](https://github.com/gabrielrigonidev/AskTheClass/actions/workflows/ci.yml)

Replays a recorded lecture as if it were live and answers student questions using only what the lecturer has already said, citing the minute it was said.

> Status: milestone 3 of 6 (vector search over what has been said; answers arrive in milestone 4). See the [roadmap](docs/architecture.md#implementation-roadmap).

## Stack

Java 25, Spring Boot 4.2, Spring Modulith, Spring AI, PostgreSQL with pgvector, Flyway, Testcontainers.

## Running locally

Requirements: JDK 25 and Docker. The tests need no API key: they use Testcontainers and stub models.

```bash
docker compose up -d   # Postgres with pgvector
./mvnw verify          # build and tests (Testcontainers starts its own database)
```

Run the application with OpenAI (embeddings with `text-embedding-3-small`; set a monthly spending limit in the OpenAI dashboard first):

```bash
export OPENAI_API_KEY=...   # PowerShell: $env:OPENAI_API_KEY = "..."
./mvnw spring-boot:run
```

Or with no key and no cost, using Ollama (`nomic-embed-text` is downloaded on the first run):

```bash
docker compose --profile ollama up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Then open [`http/lectures.http`](http/lectures.http) in IntelliJ or in VS Code with the REST Client extension: create a lecture, replay the sample captions at 10x and watch the lecture clock move with `GET /lectures/{id}`. Every chunk is embedded in the background as it closes.

## Documentation

- [Architecture and MVP plan](docs/architecture.md)
- [Architecture decision records](docs/adr/)

## License

The code is under the [MIT License](LICENSE). The MIT OpenCourseWare captions in [`datasets/lectures/mit-*.vtt`](datasets/lectures/) keep their own license, [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/) (non-commercial, with attribution); see [`datasets/README.md`](datasets/README.md).
