# AskTheClass

[![CI](https://github.com/gabrielrigonidev/AskTheClass/actions/workflows/ci.yml/badge.svg)](https://github.com/gabrielrigonidev/AskTheClass/actions/workflows/ci.yml)

Replays a recorded lecture as if it were live and answers student questions using only what the lecturer has already said, citing the minute it was said.

> Status: milestone 5 of 6 (questions answered with RAG over what has been said, streamed with citations, and a summary of every 10-minute block; the floating panel arrives in milestone 6). See the [roadmap](docs/architecture.md#implementation-roadmap).

## Stack

Java 25, Spring Boot 4.2, Spring Modulith, Spring AI, PostgreSQL with pgvector, Flyway, Testcontainers.

## Running locally

Requirements: JDK 25 and Docker. The tests need no API key: they use Testcontainers and stub models.

```bash
docker compose up -d   # Postgres with pgvector
./mvnw verify          # build and tests (Testcontainers starts its own database)
```

Run the application with OpenAI (answers with `gpt-6-luna`, embeddings with `text-embedding-3-small`; set a monthly spending limit in the OpenAI dashboard first):

```bash
export OPENAI_API_KEY=...   # PowerShell: $env:OPENAI_API_KEY = "..."
./mvnw spring-boot:run
```

Or with no key and no cost, using Ollama (`llama3.2:3b` and `nomic-embed-text` are downloaded on the first run):

```bash
docker compose --profile ollama up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Then open [`http/lectures.http`](http/lectures.http) in IntelliJ or in VS Code with the REST Client extension: create a lecture, replay the MIT lecture at 60x and watch the lecture clock move with `GET /lectures/{id}`. Every chunk is embedded in the background as it closes.

While it plays, ask questions with [`http/questions.http`](http/questions.http). The answer streams over SSE, uses only what the lecturer has said up to the moment of the question and cites the minute, with a link to it. From a real run with the MIT lecture, asking "Why does every pair of words get the same distance with one-hot vectors?" (events shortened):

```text
event:token
data:{"text":"Each word's one-hot vector has a 1 in a different position"}
...
event:token
data:{"text":" regardless of the words' meanings. [C2]"}

event:citations
data:{"citations":[{"id":"C2","source":"STORED","startMs":355670,"endMs":421660,"timestamp":"00:05:55","link":"https://ocw.mit.edu/courses/.../#t=355", ...}]}

event:done
data:{"status":"ANSWERED","promptTokens":1415,"completionTokens":131}
```

The first token arrived 0.9 to 2.2 seconds after the stream was opened.

A question about something the lecturer has not said yet gets "The lecture has not covered this yet." instead of an answer from the model's general knowledge.

Every 10 minutes of lecture also gets a summary, written a few seconds after the block ends; the last, partial block is summarized when the lecture finishes. `GET /lectures/{id}/summaries` lists them. From a real run with the MIT lecture, the block from 00:10:00 to 00:20:00:

```text
- Word embeddings should capture both distances and directions between related words, such as the relationship between young and adult animals.
- A single embedding struggles with words like "bank," whose meaning depends on context; transformers will make embeddings contextual.
- Standalone embeddings can be learned from text: words that appear in similar contexts are likely related.
- Here, context means a sentence, and co-occurrence counts how often each pair of words appears in the same sentence.
```

## Documentation

- [Architecture and MVP plan](docs/architecture.md)
- [Architecture decision records](docs/adr/)

## License

The code is under the [MIT License](LICENSE). The MIT OpenCourseWare captions in [`datasets/lectures/mit-*.vtt`](datasets/lectures/) keep their own license, [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/) (non-commercial, with attribution); see [`datasets/README.md`](datasets/README.md).
