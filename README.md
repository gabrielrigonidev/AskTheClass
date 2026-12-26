# AskTheClass

[![CI](https://github.com/gabrielrigonidev/AskTheClass/actions/workflows/ci.yml/badge.svg)](https://github.com/gabrielrigonidev/AskTheClass/actions/workflows/ci.yml)

Follows a lecture as it happens and answers student questions using only what the lecturer has already said, citing the minute it was said. The panel listens to the browser tab playing the lecture, or a recorded lecture is replayed from its captions as if it were live.

<p align="center">
  <img src="docs/images/panel-answer.png" alt="The floating panel answering a question about one-hot vectors, with a link to 00:05:55 of the lecture" width="320">
  <img src="docs/images/panel-summaries.png" alt="The floating panel listing the summaries of the 10-minute blocks of the lecture" width="320">
</p>

The floating panel following a real MIT OpenCourseWare lecture: an answer streamed with a link to the moment it relies on, and a summary of every 10 minutes.

## What it does

- **Answers grounded in the lecture so far.** A question asked at minute 23 can only use what was said by minute 23, including the last seconds, before they are even indexed. Asked too early, it gets "The lecture has not covered this yet." instead of an answer from the model's general knowledge.
- **Citations you can check.** Every answer cites the spans it uses; a citation shows what was said there and links to that moment of the video. Citations the model invents are dropped.
- **Streamed answers.** Tokens arrive over Server-Sent Events; the first one shows up about 1 to 2 seconds after the question. Reconnecting never calls the model twice.
- **Listens to the lecture.** The panel captures the audio of the tab playing the video (or a microphone), cuts it at pauses into pieces of about 15 seconds and encodes them as Opus in the browser, ten times smaller than WAV; the backend transcribes each piece with `gpt-transcribe`, guided by the lecture's glossary. The audio is never stored.
- **Block summaries.** Every 10 minutes of lecture gets a short summary a few seconds after the block ends.
- **Questions to ask the lecturer.** After every 3 minutes, the model suggests up to 2 questions about what was just said, each citing its minute; the newest pops up in the panel, and any of them can be asked to AskTheClass, copied to the lecture's chat, rated or hidden. Repeats are dropped by comparing embeddings.
- **A floating panel.** A static page that opens as an always-on-top window (Document Picture-in-Picture) to sit beside the video, with the answers, the suggested questions, the transcript so far and the block summaries.

## Results

Measured by [`RetrievalEvaluationTest`](src/test/java/com/asktheclass/qa/internal/RetrievalEvaluationTest.java) with the real models on [MIT 15.773 lecture 6](https://ocw.mit.edu/courses/15-773-hands-on-deep-learning-spring-2024/resources/15773-sp24-lecture-6-version-2_mp4/) (1 h 18 min, word embeddings), using [64 annotated questions](datasets/eval/mit-15773-sp24-lec06-embeddings.json). Full results, per question: [`docs/eval-results.md`](docs/eval-results.md).

**Retrieval** of the span that answers each question, asked one minute after it was said (30 questions):

| Chunk size (tokens) | hit@1 | hit@3 | hit@5 | MRR |
| --- | --- | --- | --- | --- |
| 150 | 0.67 | 0.83 | 0.90 | 0.759 |
| **250 (default)** | **0.70** | **0.87** | **0.90** | **0.786** |
| 400 | 0.73 | 0.87 | 0.93 | 0.804 |

250 tokens is kept: 400 is ahead by one question out of 30, and sends 60% more text to the chat model on every answer.

**Answers** with `gpt-6-luna` (chunks of 250 tokens):

| Questions | Expected | Result |
| --- | --- | --- |
| Asked after the answer was said (30) | Answered | 27 answered, all 27 citing the right span; 3 "not covered yet" |
| Asked 2 minutes before the answer (26) | Not covered yet | 21 not covered; 5 answered from related things said earlier |
| Off-topic (8) | Not covered yet | 8 not covered, 3 of them without a chat call |

The core rule held for every question: none asked before its answer retrieved or cited it.

## How it works

```mermaid
flowchart LR
    A["Tab audio, Opus pieces"] -->|"POST /audio"| T["PieceTranscriber: gpt-transcribe"]
    T -->|"one segment per piece"| S
    V[".vtt captions"] -->|"cue at its end time"| S["SegmentIngestionService"]
    S --> C["Chunker (~250 tokens)"]
    C -->|ChunkCreated| I["ChunkIndexer: embedding"]
    C -->|ChunkCreated| B["BlockSummaryTrigger"]
    C -->|ChunkCreated| SG["QuestionSuggester: structured output"]
    I --> E[("chunk_embedding (pgvector)")]
    Q["POST /lectures/{id}/questions"] -->|"position fixed at the question"| G["AnswerGenerator"]
    G -->|"search up to that position + recent speech"| E
    G -->|"numbered spans [C1], [C2]"| M["Chat model"]
    M -->|"token, citations, done (SSE)"| P["Floating panel"]
    B -->|"summary (SSE)"| P
    SG -->|"suggestion (SSE)"| P
```

- **Modular monolith** with Spring Modulith: `lecture`, `simulator`, `transcription`, `ingestion`, `retrieval`, `summary`, `suggestion` and `qa` talk through public APIs and events, and a test fails the build on a boundary violation.
- **Own pgvector tables instead of a generic vector store**, so the search is exact and filtered by lecture and by the lecture clock (`end_ms <= asked_at_ms`) in plain SQL ([ADR 0004](docs/adr/0004-own-chunk-tables.md), [ADR 0009](docs/adr/0009-exact-search-per-lecture.md)).
- **Recent speech as an extra candidate**: what was said after the last indexed chunk is searched too, so a question about the last 30 seconds is answered.
- **"Not covered yet" decided in two steps**: a distance threshold drops questions far from the lecture with no chat call; for the rest, the model replies with a marker that is never streamed. Measurements showed that no threshold alone can tell "covered" from "said in two minutes" ([ADR 0011](docs/adr/0011-model-decides-not-covered.md)).
- **No model call inside a database transaction**: asynchronous event listeners and the answer generator hold no connection while the model works.
- **Idempotent, asynchronous events** with Spring Modulith's JDBC event registry: an event delivered twice never creates a second embedding, summary or round of suggested questions.
- **Tests with no network**: Testcontainers for Postgres, deterministic stub models (a word-hashing embedding model, a scripted chat model and a scripted transcription model) for 100+ tests; the evaluation is the only test that calls OpenAI, on demand.

Every decision has a short record in [`docs/adr/`](docs/adr/); the full design is in [`docs/architecture.md`](docs/architecture.md).

## Stack

Java 25, Spring Boot 4.2, Spring AI 2.1 (OpenAI or Ollama), Spring Modulith 2.2, PostgreSQL 18 with pgvector, Flyway, JTokkit, springdoc-openapi, Testcontainers. The panel is plain HTML, CSS and JavaScript, with no build step.

## Running locally

Requirements: JDK 25 and Docker.

```bash
docker compose up -d   # Postgres with pgvector
./mvnw verify          # build and tests: no API key needed (Testcontainers and stub models)
```

**With OpenAI** (answers with `gpt-6-luna`, embeddings with `text-embedding-3-small`; set a monthly spending limit in the OpenAI dashboard first):

```bash
export OPENAI_API_KEY=...   # PowerShell: $env:OPENAI_API_KEY = "..."
./mvnw spring-boot:run
```

**With no key and no cost**, using Ollama (`llama3.2:3b` and `nomic-embed-text` are downloaded on the first run):

```bash
docker compose --profile ollama up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Then open <http://localhost:8080/panel/>:

**Live, with a lecture playing in your browser** (needs OpenAI; about US$ 0.27 per hour of audio for the transcription):

1. Open the [lecture video](https://ocw.mit.edu/courses/15-773-hands-on-deep-learning-spring-2024/resources/15773-sp24-lecture-6-version-2_mp4/) in a Chrome or Edge tab, at its start.
2. In the panel, press "Fill in the MIT example" (or give your lecture's title and, optionally, its topic, its technical terms and the video's link, which the citations use to open the video at their minute), keep "a browser tab" and press "Start listening".
3. In the share dialog, pick the video's tab and keep "Also share tab audio" on. The floating panel opens; if the browser asks for a click first, press "Open the floating panel".
4. Play the video at normal speed: the minutes in the answers count the audio heard, so a pause or a jump shifts them. Ads playing in the tab are heard too: they shift the minutes the same way and add their text to the transcript, so prefer a video without ads. The level meter shows the sound arriving, and the Transcript tab shows what was heard. Ask questions as the lecture goes on; after every 3 minutes, suggested questions pop up and stay in the Suggestions tab. "Stop" ends the lecture.

**Replayed from the captions**, with no transcription cost:

1. Under "Or replay a lecture from its captions", pick [`datasets/lectures/mit-15773-sp24-lec06-embeddings.vtt`](datasets/lectures/) at speed 1 and press "Start replay"; at the same moment, start the [lecture video](https://ocw.mit.edu/courses/15-773-hands-on-deep-learning-spring-2024/resources/15773-sp24-lecture-6-version-2_mp4/). A higher speed (20, for example) shows summaries sooner, without the video.
2. Press "Open the floating panel" and place it beside the video (Chrome or Edge).
3. Ask questions as the lecture goes on; a citation shows what was said and links to that moment of the video.

The API is described at <http://localhost:8080/swagger-ui.html> (Swagger UI, generated from the code), where every endpoint can be tried. It can also be used with [`http/lectures.http`](http/lectures.http) and [`http/questions.http`](http/questions.http) (IntelliJ, or VS Code with the REST Client extension).

To run the evaluation with the real models (a few cents): `./mvnw test -Dgroups=eval` with `OPENAI_API_KEY` set. It rewrites [`docs/eval-results.md`](docs/eval-results.md).

## Documentation

- [Architecture and MVP plan](docs/architecture.md)
- [Architecture decision records](docs/adr/)
- [Evaluation results](docs/eval-results.md)
- API reference: Swagger UI at `/swagger-ui.html` and OpenAPI 3.1 at `/v3/api-docs`, on the running application

## License

The code is under the [MIT License](LICENSE). The MIT OpenCourseWare captions in [`datasets/lectures/mit-*.vtt`](datasets/lectures/) keep their own license, [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/) (non-commercial, with attribution); see [`datasets/README.md`](datasets/README.md).
