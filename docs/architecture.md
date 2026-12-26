# AskTheClass: MVP architecture and code plan

Last updated: 2026-12-16. Work rules and build commands live in [`CLAUDE.md`](../CLAUDE.md); decisions are recorded in [`docs/adr/`](adr/).

## Overview and MVP scope

The MVP is a Spring Boot backend that replays a recorded lecture as if it were live and answers student questions using only what the lecturer has already said, citing the minute it was said. Lecture language: English. Implementation language: Java, with no Python services.

**In the MVP**

- Replay of a lecture from a `.vtt` caption file at a configurable speed (1x, 10x).
- Ingestion of caption segments, grouping into chunks and embedding generation.
- Questions answered with RAG, streamed over SSE, with timestamp citations.
- Automatic summary of every 10-minute block of the lecture.
- An evaluation set with retrieval metrics, run as a test.
- A floating panel that stays beside the video during the lecture, showing the lecture clock, streamed answers and block summaries (milestone 6, ADR 0008).

**Milestone 7, brought forward from V3**

- Live audio: the panel captures the audio of the tab playing the lecture (or a microphone), cuts it into pieces of about 15 seconds and the backend transcribes them into segments with the `EXTERNAL` feed (ADR 0012).
- An optional topic and glossary per lecture, set before it starts, to help the transcription spell technical terms and to frame the summaries.
- A panel made for listening: a sound level meter and a warning when no sound arrives, a transcript tab, citations that show the quoted text, a guided start that opens the floating panel, and a button that fills in the dataset lecture.

**Milestone 8, suggested questions**

- After every 3 minutes of lecture, the model suggests up to 2 questions a student could ask the lecturer about what was just said, each citing the span that prompted it. The panel pops the newest one up for a moment and lists them all in a Suggestions tab, where a question can be asked to AskTheClass, copied to the lecture's chat, rated or hidden (ADR 0014).

**Out of the MVP**

- Streaming transcription with text in 1 to 2 seconds (OpenAI Realtime API) and a Chrome extension side panel (V3). The extension could also draw the panel's cards over the video player itself, as translucent windows the student can move.
- Lecturer dashboard with question clustering and intent classification (V2).
- Panel extras (V2): questions that wait until the lecture covers them and are then answered ("Notify me when covered"); one-click questions ("Explain the last minute", "Summary so far", "Define" a glossary term); a "My lectures" page with Markdown export of the answers and summaries; keyboard shortcuts (`/` focuses the question) and a font size setting; the session's transcription cost in the listening bar.
- Suggested questions, later: mark a suggestion once the lecture answers it ("covered at 00:12:30"), and a "Suggest questions now" button for the last 5 minutes.
- Real authentication: the student is identified by an `X-Student-Id` header.
- A full frontend: the API is exercised with `.http` files and the floating panel.

## Stack and dependencies

A single Maven project on Spring Boot. Versions below were the latest stable releases when the project was generated.

| Layer | Choice | Role in the project |
| --- | --- | --- |
| Language | Java 25 (LTS) | Records, virtual threads, pattern matching |
| Framework | Spring Boot 4.2 (Web MVC, Validation, Actuator) | REST API, SSE, health checks |
| Modularity | Spring Modulith 2.2 (core + `spring-modulith-starter-jdbc` for the event publication registry) | Module boundaries verified in tests, events between modules |
| AI | Spring AI 2.1 (OpenAI starter; Ollama starter for the `local` profile), added in milestone 3 | Chat, embeddings, transcription (milestone 7), provider abstraction |
| Database | PostgreSQL 18 + pgvector extension | Relational data and vector search in one place |
| Data access | Spring Data JDBC starter; repositories written with `JdbcClient` | Plain SQL, simpler than JPA for `vector` types |
| Migrations | Flyway | Versioned schema |
| Tokenization | JTokkit 1.1, added in milestone 2 | Count tokens to size chunks and estimate cost |
| API docs | springdoc-openapi 3.3 (`springdoc-openapi-starter-webmvc-ui`) | OpenAPI 3.1 description at `/v3/api-docs` and Swagger UI at `/swagger-ui.html`, generated from the controllers (ADR 0013) |
| Captions | Own `.vtt` parser (one small class) | Avoids a dependency for a simple format |
| Tests | JUnit 5, AssertJ, Testcontainers (`pgvector/pgvector` image) | Integration tests against a real database |
| Observability | Micrometer + Actuator | LLM call latency, tokens spent |
| Local infra | Docker Compose | Postgres with pgvector (Ollama optional) |

Data access decision: JDBC instead of JPA because the RAG queries use pgvector operators (`<=>`), which read more clearly in plain SQL.

## Repository layout and packages

Packages are organized by business module, not by technical layer: each module exposes a small API and hides the rest in `internal`. Spring Modulith fails the build if a module reaches into another module's `internal` package.

```text
AskTheClass/
├── CLAUDE.md                   # work rules and commands
├── docker-compose.yml          # postgres + pgvector (ollama optional)
├── docker/postgres/init/       # init script: creates the asktheclass_local database
├── pom.xml
├── README.md
├── docs/
│   ├── adr/                    # architecture decisions (0001-java-only.md, ...)
│   └── architecture.md         # this document
├── notebooks/                  # Jupyter (Python): exploration and analysis, outside the runtime
│   ├── README.md
│   ├── requirements.txt
│   └── 01_chunking.ipynb ...
├── http/                       # .http requests to exercise the API
├── datasets/
│   ├── lectures/               # .vtt files of the test lectures
│   └── eval/                   # questions with the correct span annotated
└── src/
    ├── main/java/com/asktheclass/
    │   ├── AskTheClassApplication.java
    │   ├── lecture/            # lecture: registration, status, lecture clock
    │   ├── simulator/          # .vtt replay at real pace
    │   ├── transcription/      # milestone 7: audio pieces -> segments
    │   ├── ingestion/          # segments -> chunks
    │   ├── retrieval/          # embeddings + vector search
    │   ├── summary/            # per-block summaries
    │   ├── suggestion/         # milestone 8: questions to ask the lecturer
    │   ├── qa/                 # questions, prompt, streaming
    │   └── shared/             # common types (LectureId), properties, token counter
    ├── main/resources/
    │   ├── application.yml
    │   ├── application-local.yml
    │   ├── db/migration/       # V1__lecture.sql, V2__event_publication.sql, ...
    │   ├── prompts/            # qa-system.st, block-summary.st
    │   └── static/panel/       # floating panel: HTML, CSS and plain JavaScript, no build step
    └── test/java/com/asktheclass/
        ├── ModularityTest.java
        ├── <module>/           # tests per module
        └── eval/               # RetrievalEvaluationTest
```

Every module has the same internal shape:

- `lecture/LectureService.java`: the module's public API (what other modules may call).
- `lecture/LectureStarted.java`: events published by the module, as records.
- `lecture/internal/`: repositories, controllers, implementations.

Prompts live in `.st` files (Spring AI templates), outside the Java code: a prompt can be tuned without recompiling, and its changes are versioned clearly.

### The notebooks folder

`notebooks/` holds Python Jupyter notebooks for exploring and measuring; they are not part of the running system. They read the same files in `datasets/` and, when needed, the same Postgres.

| Notebook | What it investigates | Related milestone |
| --- | --- | --- |
| `01_chunking.ipynb` | Chunk size and overlap; token distribution in a real lecture | 2. Simulated lecture |
| `02_embeddings.ipynb` | 2D projection (UMAP or t-SNE) of the embeddings, colored by lecture minute | 3. Vector search |
| `03_retrieval_eval.ipynb` | Charts of the hit@k, MRR and `max-distance` tables that `RetrievalEvaluationTest` writes to `docs/eval-results.md` | 6. Evaluation and README |
| `04_prompts.ipynb` | Experiments with the QA and summary prompts before fixing the `.st` files | 4 and 5 |
| `05_question_clustering.ipynb` | Prototype of question clustering for the lecturer dashboard | V2 |

Folder rules:

- Dependencies in `notebooks/requirements.txt`; `notebooks/README.md` explains how to create the environment and run.
- The key comes from `OPENAI_API_KEY`, never written in a cell.
- Outputs are kept only in final notebooks, which GitHub renders; drafts go through `nbstripout` before commit.
- Conclusions do not stay locked in a notebook: they become a parameter, an ADR or a chart in the README.

## Modules, responsibilities and main classes

Six business modules plus `shared`; milestone 7 adds a seventh, `transcription`. Modules talk through a small public API or through events; no module reads or writes another module's tables.

### lecture

Owns the lecture lifecycle and the lecture clock, the current position in milliseconds.

- `LectureService`: creates the lecture, changes its status (`CREATED → LIVE → FINISHED`) through `start(lectureId, feed)`, `startIfCreated(lectureId, feed)` and `finish(lectureId, feed)`, moves the clock forward with `advanceTo(lectureId, feed, positionMs)`, locks a live lecture for a caller's transaction with `lockLive(lectureId, feed)` and exposes `currentPositionMs(lectureId)`.
- `LectureFeed`: who sends the transcript, `REPLAY` (the simulator) or `EXTERNAL` (a client of the segments API). It is set when the lecture starts and is the lecture's only writer: moving the clock or finishing the lecture from the other feed answers `409`.
- The clock is the `lecture.position_ms` column, with no in-memory copy: it survives a restart, and reading it is one primary-key lookup per question. Every change reads the row with `SELECT ... FOR UPDATE`, so writers of the same lecture are serialized until commit. The clock never moves backwards.
- From milestone 7, a lecture may have a `topic` (one or two sentences) and a `glossary` (terms), given when it is created and exposed by `LectureService.get`. Transcription uses the glossary, summaries the topic (ADR 0012).
- Events: `LectureStarted`, `LectureFinished`.

### simulator

Turns a `.vtt` file into a stream of segments at the pace of the real lecture.

- `VttParser`: reads the file and returns `List<CaptionCue>` (start, end, text). Skips `NOTE`, `STYLE` and `REGION` blocks, removes markup and non-speech annotations (`[INAUDIBLE]`, `[LAUGHTER]`) and decodes entities. Speaker labels (`AUDIENCE:`) are kept, because questions from the room are part of the lecture. It does not merge cues broken mid-sentence: the chunker joins sentences across segments.
- `LectureReplayer`: on a virtual thread, sends each cue to ingestion **at the cue's end time** (the text only exists once it has been spoken), in order of end time. Delivery times are computed from the replay start divided by the speed factor, so processing time does not accumulate as drift. When the file ends it calls `SegmentIngestionService.finish(lectureId, REPLAY)`. If a delivery fails, the error is logged and the lecture finishes where the replay stopped, so students keep what was said and the lecture does not stay `LIVE` with no one feeding it.
- `ReplayPacer`: `awaitUntil(Instant)`, the waiting abstraction. Production sleeps; tests use an instant pacer, so a whole `.vtt` replays without `sleep`.
- `ReplayController`: `POST /lectures/{id}/simulate?speed=10` parses the file first (a bad file leaves the lecture `CREATED`), then calls `LectureService.start(lectureId, REPLAY)` and starts the replayer.

### transcription (milestone 7)

Turns pieces of live audio into segments, as a second source next to the simulator (ADR 0012).

- `AudioController`: `POST /lectures/{id}/audio` receives one piece (multipart `audio`, up to `max-piece-seconds`) and its `offsetMs` from the start of the capture. It answers once the piece is transcribed and ingested, with the piece's `startMs`, `endMs`, `text` and `transcriptionMs`; the panel sends the next piece only then, so pieces of a lecture arrive in order.
- `AudioPiece`: the piece and its duration, read from the file itself: Opus in Ogg (`OggOpusAudio`, from the granule position of the last page), as the panel sends it, or 16-bit PCM WAV (`WavAudio`, from the header). Anything else answers `400`.
- `AudioPieceService`: rejects with `409`, before paying for the transcription, a piece for a replayed or finished lecture and a piece that starts before the lecture clock (pieces do not overlap, so such a piece was sent already). Then it transcribes the piece, with no transaction open, and ingests its text as one segment, from `offsetMs` to `offsetMs` plus the duration, through `startIfCreated` and `SegmentIngestionService.ingest(lectureId, EXTERNAL, segment)`, which check the feed and the status again under the lecture lock.
- `PieceTranscriber`: calls Spring AI's `TranscriptionModel` (OpenAI `gpt-transcribe`) with the configured language (`asktheclass.transcription.language`) and a prompt made of the lecture's glossary and the end of the text said before the piece (`previous-text-chars`), so technical terms are spelled consistently. It sets the model on every request: Spring AI replaces the configured model with its own default when request options leave it out. A model failure answers `502`, and the panel sends the piece again once.
- The audio is never stored. A piece the model returns empty creates no segment and does not move the clock.
- With no transcription model configured (the `local` profile), the endpoint answers `503`.

### ingestion

Receives segments, stores the raw text and closes chunks.

- `SegmentIngestionService`: public API.
  - `ingest(lectureId, feed, segment)`: calls `LectureService.advanceTo(lectureId, feed, segment.endMs)` first (which locks the lecture row and rejects segments behind the clock or from another feed), persists the segment and hands it to the chunker.
  - `finish(lectureId, feed)`: locks the lecture, closes the open chunk and finishes the lecture in one transaction, so segments still arriving wait and are then rejected.
  - `segmentsAfter(lectureId, afterMs, limit)`: the stored segments that end after a time, in order; the source of the transcript.
  - `segmentsBetween(lectureId, fromMs, toMs)`: the segments that ended in a time range, with their times; the source of the suggested questions.
  - `textBetween(lectureId, fromMs, toMs[, maxTokens])`: raw text of the segments that ended in a time range, as a `TranscriptExcerpt` with its start and end. The source of recent speech (capped at `maxTokens` by dropping the oldest segments) and of block summaries (uncapped). Summaries read segments rather than chunks so the overlap sentence repeated between chunks is summarized once.
- `Chunker`: one `ChunkAssembler` per live lecture. Segments are joined into sentences first; a sentence spans from the earliest start of its segments (cues can overlap) to the end of the segment where it ends, and a chunk starts at the earliest start of its sentences. Sentences fill a chunk until the next one would take it past about 250 tokens (counted with JTokkit, `cl100k_base`, with special tokens such as `<|endoftext|>` counted as ordinary text); the chunk then closes and its last sentence opens the next one as overlap. Text without sentence punctuation is cut at a segment end once the unfinished sentence passes the target size.
- The open buffer lives in memory as a cache of what is stored. Rebuilding it from the stored segments on every call would be simpler but quadratic over a lecture (ADR 0010). Under the lecture lock, every call checks that the buffer has taken exactly the stored segments; after a rolled-back transaction or a restart it is rebuilt from `transcript_segment`, and the chunks it closes on the way, already stored, are dropped. Changing the chunking settings while a lecture is live is not supported: the rebuild logs a warning when its chunk count differs from the stored one.
- `TranscriptController`: `GET /lectures/{id}/transcript?afterMs=` returns, in order, up to 500 segments that end after `afterMs`, with `more` set when there are others; a client reads the rest by passing the last `endMs`.
- `SentenceSplitter`: splits text into sentences (the JDK's `BreakIterator`, no extra dependency).
- Event: `ChunkCreated(chunkId, lectureId, seq, startMs, endMs, text)`. The chunk row is persisted in the same transaction that publishes the event.

### retrieval

Embeddings and vector search. The core of the RAG and the main place where NLP is applied. Owns the `chunk_embedding` table, filled from the `ChunkCreated` payload, so it never reads ingestion's tables.

- `ChunkIndexer`: listens to `ChunkCreated` with no transaction; if the chunk is not indexed yet, generates the embedding with Spring AI's `EmbeddingModel` and inserts it with `ON CONFLICT DO NOTHING`. No connection is held while the model is called.
- `ChunkSearch`: public API.
  - `indexedUpToMs(lectureId, upToMs)`: end of the latest indexed chunk that ended by `upToMs`.
  - `search(SearchRequest)`: takes `lectureId`, question text, `upToMs`, `k` and an optional `RecentSpeech` (start, end, text), which must have ended by `upToMs`. Embeds the question and the recent speech in one batched call, computes the distance to every indexed chunk of the lecture with `end_ms <= :upToMs` (`embedding <=> :q`, exact search, ADR 0009), scores the recent speech as one extra virtual candidate, drops every candidate above `max-distance` and returns the nearest `k` plus the question embedding (`SearchResult`). It opens no transaction, so no connection is held while the embedding model is called.
- `RetrievedChunk`: record with id (empty for the virtual candidate), text, timestamps, distance and source (`STORED` or `RECENT`).

### summary

Incremental summary per 10-minute block.

- `BlockSummaryTrigger`: listens to `ChunkCreated`; a chunk that ends past a block boundary means the blocks before it are complete, and those with no summary yet are summarized. On `LectureFinished`, it also summarizes the partial last block. Both listeners run with no transaction (`propagation = NOT_SUPPORTED`), so no connection is held while the model is called.
- `BlockSummarizer`: under a per-lecture lock, skips blocks that already have a summary or no speech, reads each block's text with `SegmentIngestionService.textBetween`, calls the `ChatClient` (2 to 4 bullet points, only from the transcript) and, in a short transaction, inserts with `ON CONFLICT DO NOTHING` and publishes `BlockSummarized`.
- `SummaryService`: public API to list the summaries of a lecture.
- `SummaryStream`: one multicast sink per lecture with open streams (`LiveStreams`). A stream subscribes to the live sink first, then reads the stored summaries, and sends each block once, so a summary written in between is not missed. A `@TransactionalEventListener` pushes `BlockSummarized` after the commit. The stream stays open until the client leaves or the async timeout (2 minutes) ends it; `EventSource` reconnects and gets the stored ones again.
- Event: `BlockSummarized(lectureId, summary)`.

### suggestion (milestone 8)

Questions a student could ask the lecturer, one round per 3-minute window of lecture (ADR 0014).

- `SuggestionTrigger`: listens to `ChunkCreated` with no transaction; a chunk that ends past a window's end means everything said in the window is stored.
- `QuestionSuggester`: for every window the chunk has passed with no round yet, claims it by inserting its `suggestion_round` row (`ON CONFLICT DO NOTHING`), so an event delivered twice never calls the model twice. It reads the window's segments with `SegmentIngestionService.segmentsBetween`, groups them into numbered spans of about 30 seconds (`Span`), and calls the `ChatClient` with the lecture topic, the latest block summary, the last 10 questions suggested and the spans (`SuggestionPrompt`). The reply is structured output (`responseEntity(ModelReply.class)`): up to 2 questions, each with a kind (`CLARIFY`, `DEEPER`, `EXAMPLE`, `CONNECT`) and the id of the span that prompted it. Questions citing an id the prompt did not have are dropped; the rest are embedded and, in a short transaction, those within `duplicate-distance` of a question already suggested for the lecture are dropped (pgvector, so two questions of one round are compared too), the others stored, and `QuestionsSuggested` published. That transaction first takes a Postgres advisory lock for the lecture: two rounds of one lecture can run at the same time, and the second one to store waits and then compares its questions with those of the first.
- `SuggestionService`: public API to list a lecture's suggestions, each with the quoted span and a link to that moment of the video, and to record the student's feedback.
- `SuggestionStream`: like `SummaryStream`, the stored suggestions then each new one, pushed after the commit through `LiveStreams`.
- Event: `QuestionsSuggested(lectureId, questions)`.

### qa

Student questions and streamed answers.

- `QuestionController`: `POST` registers the question; `GET` opens the SSE stream of the answer.
- `QuestionService`:
  1. On `POST`, reads `LectureService.currentPositionMs` once and stores it as `asked_at_ms` with status `PENDING`; that is the position the answer uses, however late the stream is opened.
  2. Opens the answer stream, starts `AnswerGenerator` on a virtual thread and returns the `questionId` (`202 Accepted`).
  3. Serves `GET` from the in-memory stream while the answer is generated and from the database once it is stored. A `PENDING` question with no stream (generation lost to a restart) is marked `FAILED`.
- `AnswerGenerator`, on its own thread:
  1. Recent speech: text between `ChunkSearch.indexedUpToMs` and `asked_at_ms`, read with `SegmentIngestionService.textBetween`, which drops the oldest segments beyond `retrieval.recent-max-tokens`. It covers the open chunk and chunks not yet embedded, so a question about what was just said still finds it.
  2. Calls `ChunkSearch.search`. With no candidate under `max-distance`, the answer is the fixed "not covered yet" message and **the chat model is not called**.
  3. Otherwise builds the prompt and streams the model output through `ChatClient.stream()`. If the model replies `NOT_COVERED`, the marker is never streamed and the fixed message is shown instead (ADR 0011).
  4. Stores the answer, citations, question embedding, model and token counts in `question`, then sends `citations` and `done` and closes the stream.
  - No transaction is open while a model is called: every read and write is a single short statement.
- `PromptBuilder`: numbers the candidates as `[C1]`, `[C2]` with their time ranges (recent speech marked "just said") and tells the model to answer only from them, cite them by id, answer in the language of the question and reply `NOT_COVERED` when they do not answer it.
- `CitationResolver`: turns `[C2]` or `[C1, C3]` in the answer into a timestamp (`00:42:10`) and a link to the moment in the lecture's `sourceUrl` (`#t=` or YouTube's `t=`); drops ids that were not in the prompt.
- `AnswerStreams`: one replaying sink per answer in progress, so a client that opens the stream late or reconnects mid-answer gets it from the start without a second model call. It is removed only after the answer is stored.

### shared

- Value types: `LectureId` (a record with validation). The student has no value type: the `X-Student-Id` header is a validated string (letters, digits, `.`, `_` and `-`, up to 64 characters). Positions are plain `long` milliseconds named `...Ms`; `Timestamps.format(ms)` renders them as `hh:mm:ss`.
- `NotFoundException`, `ConflictException` and `InvalidInputException`: base classes for domain errors, rendered as Problem Details with 404, 409 and 400 by one `@RestControllerAdvice`.
- `AskTheClassProperties`: `@ConfigurationProperties("asktheclass")`, validated at startup.
- `SharedConfiguration`: turns on `AskTheClassProperties` and provides the `Clock` bean. There is no AI configuration class: `AnswerGenerator` and `BlockSummarizer` build their `ChatClient` from the `ChatClient.Builder` that Spring AI configures, and the model and its options come from `spring.ai.openai.chat.options` in `application.yml`.
- `OpenApiConfiguration` describes the API for Swagger UI, and `PanelConfiguration` serves the panel at `/panel/` (`/panel` redirects there).
- `LiveStreams`: pushes items to the streams a lecture has open, for the summary and suggestion streams. One sink per lecture, counted in and out by its streams under the map's lock for that lecture, so a stream never subscribes to a sink another one has just removed; emissions are serialized, because two transactions of one lecture can commit at the same moment and a Reactor sink refuses concurrent emissions.
- `VideoLinks`: the lecture's video at a moment (`?t=` for YouTube, `#t=` otherwise), for citations and suggested questions.
- `TokenCounter`: facade over JTokkit, used by the chunker and to cap the recent speech that goes into the answer prompt.

## Data model and Flyway migrations

One migration per table, each table owned by exactly one module. Migrations are numbered in the order the milestones need them. The vector size is the Flyway placeholder `${embedding_dimensions}`: 1536 by default (`text-embedding-3-small`). Changing the embedding model requires a new migration and a reindex.

| Migration | Table | Owner | Main columns | Milestone |
| --- | --- | --- | --- | --- |
| `V1__lecture.sql` | `lecture` | lecture | `id uuid`, `title`, `source_url`, `status`, `position_ms`, `created_at`, `started_at`, `finished_at` | 1 |
| `V2__event_publication.sql` | `event_publication` | Spring Modulith | Schema shipped with `spring-modulith-events-jdbc` for PostgreSQL | 2 |
| `V3__transcript_segment.sql` | `transcript_segment` | ingestion | `id`, `lecture_id`, `start_ms`, `end_ms`, `text` | 2 |
| `V4__chunk.sql` | `chunk` | ingestion | `id`, `lecture_id`, `seq`, `start_ms`, `end_ms`, `text`, `token_count` | 2 |
| `V5__lecture_feed.sql` | `lecture` | lecture | adds `feed` (`REPLAY` or `EXTERNAL`), set when the lecture starts | 2 |
| `V6__chunk_embedding.sql` | `chunk_embedding` | retrieval | `chunk_id`, `lecture_id`, `start_ms`, `end_ms`, `text`, `embedding vector`, `model`; also `CREATE EXTENSION vector` | 3 |
| `V7__question.sql` | `question` | qa | `id`, `lecture_id`, `student_id`, `asked_at_ms`, `text`, `embedding vector`, `status`, `answer`, `citations jsonb`, `model`, `prompt_tokens`, `completion_tokens`, `created_at`, `answered_at` | 4 |
| `V8__block_summary.sql` | `block_summary` | summary | `id`, `lecture_id`, `block_index`, `start_ms`, `end_ms`, `summary`, `model`, `prompt_tokens`, `completion_tokens`, `created_at` | 5 |
| `V9__lecture_context.sql` | `lecture` | lecture | adds `topic text` and `glossary text[]`, both optional | 7 |
| `V10__suggestion.sql` | `suggestion_round`, `suggested_question` | suggestion | `suggestion_round`: `lecture_id`, `round_index`, `start_ms`, `end_ms`, `model`, token counts; `suggested_question`: `id`, `lecture_id`, `round_index`, `kind`, `text`, `start_ms`, `end_ms`, `quote`, `embedding vector`, `feedback` | 8 |

`question.citations` is `jsonb` rather than `uuid[]` because a citation of recent speech has a time range but no chunk id. Each citation also keeps the text it quotes; answers stored before milestone 7 have none.

There are no foreign keys between tables of different modules: ownership is enforced by the module APIs, and the database does not couple the modules.

Indexes:

- `chunk(lecture_id, seq)` unique, and `transcript_segment(lecture_id, end_ms)`.
- `chunk_embedding(lecture_id, end_ms)`: the RAG filter by lecture and position. Search computes the distance to each selected chunk; there is no HNSW index (ADR 0009).
- `block_summary(lecture_id, block_index)` unique: no duplicate summary if the event arrives twice.
- `suggestion_round(lecture_id, round_index)` primary key: the insert claims the window, so it gets one round however many times the event arrives.

Why no HNSW: an approximate index over all lectures applies the lecture and position filter after the scan, so it can return fewer than k rows once several lectures are stored. One lecture has only tens to hundreds of chunks, so exact search per lecture is fast, exact and deterministic (ADR 0009).

`question.embedding` and the token counters are stored from the MVP on. In V2, question clustering and the cost report use this data without a new migration.

## REST API and SSE

Nine endpoints cover the MVP; milestone 7 adds two more, for live audio and the transcript, and milestone 8 three, for the suggested questions. Errors follow Problem Details (RFC 9457), which Spring Boot supports out of the box.

| Method | Route | Module | What it does |
| --- | --- | --- | --- |
| POST | `/lectures` | lecture | Creates the lecture (`title`, `sourceUrl`; from milestone 7, optional `topic` and `glossary`) and returns its id |
| GET | `/lectures/{id}` | lecture | Status and current position of the lecture |
| POST | `/lectures/{id}/simulate?speed=10` | simulator | Starts the replay of a `.vtt` uploaded as multipart (field `file`); answers `202 Accepted` |
| POST | `/lectures/{id}/segments` | ingestion | Receives an external segment; the first one starts a `CREATED` lecture with the `EXTERNAL` feed; a replayed lecture answers `409` |
| POST | `/lectures/{id}/audio` | transcription | Milestone 7: receives a piece of audio (multipart: `audio` as Opus in Ogg or WAV, `offsetMs`), transcribes it and ingests its text as one segment with the `EXTERNAL` feed; answers with the piece's times and text, `409` for a piece behind the clock or a replayed lecture, `502` when the model fails, `503` with no transcription model |
| POST | `/lectures/{id}/finish` | ingestion | Closes the open chunk and finishes a lecture fed through the segments API; a replayed lecture finishes on its own and answers `409` |
| GET | `/lectures/{id}/transcript?afterMs=0` | ingestion | Milestone 7: what was said so far, as the stored segments that end after `afterMs`, in order, 500 at most, with `more` when there are others; used by the panel's transcript tab |
| GET | `/lectures/{id}/summaries` | summary | Lists the per-block summaries |
| GET | `/lectures/{id}/summaries/stream` | summary | SSE stream of the lecture's summaries (`summary` events, `id` = block index): those already written, then each new one; used by the floating panel |
| GET | `/lectures/{id}/suggestions` | suggestion | Milestone 8: the suggested questions so far, oldest first, each with its `kind`, the cited span (`startMs`, `endMs`, `timestamp`, `quote`, `link`) and the student's `feedback` |
| GET | `/lectures/{id}/suggestions/stream` | suggestion | SSE stream of the suggested questions (`suggestion` events, `id` = suggestion id): those stored, then each new one; used by the floating panel |
| PUT | `/suggestions/{id}/feedback` | suggestion | Body `{"feedback"}`: `USEFUL`, `NOT_USEFUL` or `DISMISSED` (hidden by the panel); answers `204` |
| POST | `/lectures/{id}/questions` | qa | Registers the question (`X-Student-Id` header, body `{"text"}`), fixes `asked_at_ms`, starts the answer and answers `202` with `questionId`, `askedAtMs` and the stream URL |
| GET | `/questions/{id}/stream` | qa | SSE stream of the answer |

The answer stream emits three event types:

- `token`: `{"text"}`, a piece of the answer text, as the model generates it. Data is JSON, so spaces at the start of a piece survive.
- `citations`: at the end, the cited spans with `id`, `source` (`STORED` or `RECENT`), `chunkId`, `startMs`, `endMs`, the formatted `timestamp`, a `link` to that moment and the cited `text`, so a client can show what was said without opening the video.
- `done`: closes the stream with the `status` (`ANSWERED`, `NOT_COVERED` or `FAILED`) and the token counts of the call, empty when the model was not called.

Separating the question `POST` from the stream `GET` lets a client reconnect without resending the question, and lets each part be tested on its own. The answer is generated once per question, whether zero, one or many clients open the stream.

The running application describes this API in OpenAPI 3.1 at `/v3/api-docs` and serves Swagger UI at `/swagger-ui.html` (ADR 0013): every operation with its statuses, the Problem Details errors and the type of each stream event. Swagger UI shows an answer stream once it closes; the summary and suggestion streams stay open, so they are read with `EventSource`, `curl -N` or the panel.

### Floating panel

The MVP's only frontend (ADR 0008), added in milestone 6: a static page served by the application at `/panel/`, written in HTML, CSS and plain JavaScript, with no framework and no build step.

- The page opens an always-on-top window with the Document Picture-in-Picture API (Chrome and Edge), so the panel stays beside the video whatever app plays it. Other browsers get the same panel in a normal small window.
- Files in `src/main/resources/static/panel/` (`index.html`, `panel.css`, `panel.js`; from milestone 7, `live-audio.js` and the audio worklet `piece-recorder.js`), served at `/panel/` (`/panel` redirects, because the page loads its files by relative path).
- The page follows a lecture by id (`?lecture=` in the URL) or starts a replay of an uploaded `.vtt` at a chosen speed. "Open the floating panel" moves the panel element into the Picture-in-Picture window, so the same scripts keep running; elsewhere it opens `?popup=1` in a small window.
- It shows the lecture clock (`GET /lectures/{id}`, read every second), a field to ask a question (`POST /lectures/{id}/questions`, with a student id kept in `localStorage`) and the answers, newest first, streamed from `GET /questions/{id}/stream`. When the citations arrive, `[C1]` markers become buttons that show the quoted text under the answer, with a link that opens the video at that moment; invented ids are dropped. A transcript tab shows what was said so far, in paragraphs of about 20 seconds, read every 3 seconds from `GET /lectures/{id}/transcript` and kept scrolled to the end unless the student scrolls up. A summaries tab lists the block summaries from `GET /lectures/{id}/summaries/stream`, with a count of the new ones.
- Text from the server or the model is inserted with `textContent`, never as HTML, and only `http` or `https` links are followed.
- Look (milestone 7, before the demo GIF): a dark theme of translucent "glass" cards on a near-black background, with a teal accent (`#2dd4bf`), pill-shaped buttons and tabs, and the system's fonts, so the panel loads nothing from the network. Inside the one floating window, the cards stack like separate windows: a control bar with the lecture clock, the listening bar with a small live waveform of the sound level, the question field, and each answer as a teal-tinted card with its citations as chips and the quoted text as a card laid over it. A web page gets a single, opaque floating window, so truly separate overlapping windows wait for the browser extension (V3).
- It uses only the public API; the summary stream and the transcript are the endpoints added for it.
- From milestone 7, a third way to start: "Listen to a lecture as it plays". The student gives the title and, optionally, a topic, a glossary (terms separated by commas) and the video's link, which only lets the citations open the video at their minute (the transcription comes from the audio, never from the link); chooses a browser tab or the microphone, and picks the tab playing the lecture in the browser's share dialog. An `AudioWorklet` (`piece-recorder.js`) turns the audio into 16 kHz mono; `live-audio.js` cuts it into pieces at the first pause after 10 seconds, or at the quietest moment by 20 seconds, skips the pieces with less than half a second of speech, encodes each one as Opus in Ogg and posts them one at a time to `POST /lectures/{id}/audio`, retrying once after a network or server error. The panel shows how much it has heard, a sound level meter, how many pieces wait and the last text transcribed; after 20 seconds without any sound it warns that the video may be paused or the tab's audio not shared. "Stop", or the browser's "Stop sharing", sends the last piece and calls `POST /lectures/{id}/finish` once the lecture has started.
- From milestone 8, a Suggestions tab lists the suggested questions, newest first, from `GET /lectures/{id}/suggestions/stream`, with a count of the new ones. A new one also pops up above the question field for 20 seconds, at most once every 2 minutes, and stays while the pointer or the focus is on it; "Pop-ups off" keeps only the tab, and the choice is kept in `localStorage`. Each card shows the kind and the minute it cites, which opens the quoted span like a citation, and has "Ask AskTheClass" (the question goes through the usual questions API; when the answer is "not covered yet", the card says it is a good one to ask the lecturer), "Copy" (to paste in the lecture's chat; the text is selected when the browser refuses the clipboard), 👍, 👎 and a button that hides it.
- Listening is the page's first form; the replay and following by id sit below it. "Fill in the MIT example" fills the form with the dataset lecture, and the form keeps its last values in `localStorage`. Once the capture runs, the page tries to open the floating panel itself; the browser may refuse without a recent click, and the page then asks for one click on "Open the floating panel" before playing the video.

## Main flows and events

Two independent flows meet in the database: ingestion stores chunks with embeddings, and a question only searches chunks the lecture clock has already passed.

```mermaid
flowchart LR
    subgraph Ingestion
        R[LectureReplayer] -->|cue at end time| S[SegmentIngestionService]
        T[PieceTranscriber, milestone 7] -->|audio piece as segments| S
        S -->|advanceTo| L[LectureService]
        S --> C[Chunker]
        C -->|ChunkCreated| I[ChunkIndexer]
        C -->|ChunkCreated| B[BlockSummaryTrigger]
        C -->|ChunkCreated| SG[SuggestionTrigger, milestone 8]
        I --> E[(chunk_embedding)]
    end
    subgraph Question
        P[POST /questions] -->|asked_at_ms| Q[QuestionService]
        Q -->|recent speech| S
        Q -->|search up to asked_at_ms| K[ChunkSearch]
        K --> E
        Q --> PB[PromptBuilder] --> M[ChatClient.stream] --> A[AnswerStreams] -->|token, citations, done| G[GET /stream]
    end
```

In ingestion, the `ChunkCreated` consumers run asynchronously (`@ApplicationModuleListener`), so a slow OpenAI call never delays the replay. In the question flow, the vector search is the step that enforces the core domain rule.

The same flows in text:

1. Ingestion: `LectureReplayer` → `SegmentIngestionService.ingest` (stores the segment, `LectureService.advanceTo`) → `Chunker` → `ChunkCreated` event → `ChunkIndexer` (embedding) and `BlockSummaryTrigger` (summary), both asynchronous. At the end of the file, or when a delivery fails: `SegmentIngestionService.finish` (closes the open chunk) → `LectureService.finish` → `LectureFinished`, in one transaction.
2. Question: `POST /lectures/{id}/questions` → `QuestionService` fixes `asked_at_ms` from `LectureService.currentPositionMs` → recent speech from `SegmentIngestionService.textBetween` → `ChunkSearch.search` → (no candidate: fixed "not covered yet" answer) → `PromptBuilder` → `ChatClient.stream()` (the model may reply `NOT_COVERED`) → `token` events over SSE → answer, citations and token counts stored in `question` → `citations` and `done` events.
3. Live audio (milestone 7): the panel → `POST /lectures/{id}/audio` with a piece and its offset → `PieceTranscriber` (`TranscriptionModel`, prompt with the glossary and the previous text) → one segment from the offset to the offset plus the piece's duration → `SegmentIngestionService.ingest` with the `EXTERNAL` feed → the ingestion flow above, unchanged. "Stop" → the last piece, then `POST /lectures/{id}/finish`.
4. Suggested questions (milestone 8): `ChunkCreated` → `SuggestionTrigger` → `QuestionSuggester` claims each 3-minute window the chunk has passed → the window's segments as numbered spans → `ChatClient` with structured output → questions citing invented ids dropped → embeddings → repeats dropped, the rest stored in `suggested_question` with `QuestionsSuggested`, in one short transaction → `SuggestionStream` → the panel.

| Event | Published by | Consumed by |
| --- | --- | --- |
| `LectureStarted` | lecture | none in the MVP; hook for notifications in V2 |
| `ChunkCreated` | ingestion | retrieval (embedding), summary (block boundary check), suggestion (window boundary check) |
| `BlockSummarized` | summary | summary's `SummaryStream`, for the floating panel (milestone 6); basis for notifying students in V2 |
| `QuestionsSuggested` | suggestion | suggestion's `SuggestionStream`, for the floating panel (milestone 8) |
| `LectureFinished` | lecture | summary (summarizes the partial last block) |

The JDBC event publication registry keeps only publications still waiting for a listener: completed ones are deleted (`spring.modulith.events.completion-mode: delete`, ADR 0003), because `ChunkCreated` carries the chunk text.

## Configuration and profiles

Three profiles cover the project's uses. The OpenAI key comes only from the `OPENAI_API_KEY` environment variable, never from the repository.

| Profile | Chat | Embeddings | Database | Use |
| --- | --- | --- | --- | --- |
| default | OpenAI `gpt-6-luna`, at most 1000 completion tokens per answer (reasoning included) | `text-embedding-3-small` | `asktheclass` | Development and demo |
| `local` | Ollama `llama3.2:3b` | Ollama, `nomic-embed-text` (768 dimensions) | `asktheclass_local` | Run with no key and no cost |
| `test` | Deterministic stub | Deterministic stub: words hashed into a vector, so texts that share words are close | Testcontainers | Automated tests, no network |

The `local` profile uses its own database because the vector size changes with the Ollama model and cannot share a schema created with 1536 dimensions. The Docker Compose init script creates both databases.

The OpenAI and Ollama starters are both on the classpath, so each model type names its provider in `spring.ai.model.*`: `openai` by default, `ollama` in `local` and `none` in `test`, where stub beans replace the models. Model types the application does not use (image, audio, moderation) are switched off. Without `OPENAI_API_KEY` the default profile fails at startup.

From milestone 7, transcription (`spring.ai.model.audio.transcription`, `none` until then) is `openai` by default and `none` in `local` (Ollama does not transcribe) and in `test`, where a stub returns scripted text. The OpenAI model is `gpt-transcribe` (`spring.ai.openai.audio.transcription.model`), at US$ 0.0045 per minute of audio, about US$ 0.35 for the 78-minute MIT lecture (ADR 0012).

Own properties, in an `@ConfigurationProperties("asktheclass")` validated at startup:

```yaml
asktheclass:
  ai:
    embedding-dimensions: 1536   # also feeds the Flyway placeholder
  chunking:
    target-tokens: 250
    overlap-sentences: 1
  retrieval:
    top-k: 5
    max-distance: 0.75           # pre-filter: no candidate within it means "not covered yet" with no chat call (ADR 0011)
    recent-max-tokens: 600       # cap for the recent-speech candidate
  summary:
    block-minutes: 10
  suggestions:                   # milestone 8
    enabled: true
    window-minutes: 3            # one round of suggestions per window
    max-per-round: 2
    duplicate-distance: 0.2      # a question this close to one already suggested is a repeat
  simulator:
    default-speed: 1.0
  transcription:                 # milestone 7
    model: gpt-transcribe
    language: en                 # blank lets the model detect it
    previous-text-chars: 200     # end of the previous piece's text, sent in the transcription prompt with the glossary
    max-piece-seconds: 30
```

The suggested questions cost one chat call per 3-minute window: on the MIT lecture, 25 calls with about 1,500 prompt and 340 completion tokens each, plus one embedding call per round with questions.

Set a monthly spending limit in the OpenAI dashboard before the first real call.

## Testing and evaluation strategy

Four levels of tests. Only the evaluation calls OpenAI for real, and it runs on demand, outside the normal build.

| Level | What it covers | Tools | Runs in CI |
| --- | --- | --- | --- |
| Unit | `VttParser`, `SentenceSplitter`, `Chunker`, `PromptBuilder`, `CitationResolver`, `NotCoveredFilter`, and the spans, windows and reply filter of the suggested questions | JUnit, AssertJ | Yes |
| Modularity | No module touches another's `internal`; generates the module documentation | Spring Modulith `ApplicationModules.verify()` | Yes |
| Integration | Ingestion → chunk → embedding → search, with real Postgres and stub models | Testcontainers (`pgvector/pgvector`), Modulith `Scenario` for events | Yes |
| Evaluation | Retrieval and answer quality on a real lecture | `RetrievalEvaluationTest` tagged `eval`, real key, a few cents per run | No, manual |

**Tests worth showcasing in the README**

- The RAG never uses a span the lecturer has not said yet (filter `end_ms <= asked_at_ms`, cues delivered at their end time).
- A question about something said seconds ago is answered from recent speech, before its chunk is closed or embedded.
- An answer only cites ids that were in the prompt; an id invented by the model is dropped by `CitationResolver`.
- A question far from anything said returns the "not covered yet" message without calling the chat model; when the model says the spans do not answer, its marker is never streamed.
- Reconnecting to the stream mid-answer or after it ends does not call the model again.
- A `ChunkCreated` event delivered twice creates no duplicate embedding or summary.
- A suggested question cites a span of the window it was suggested for, never what came after; invented span ids and repeats of earlier questions are dropped, also between two rounds storing at the same moment, and an event delivered twice never calls the model again (`SuggestionTest`).
- Items emitted to a lecture's streams from many threads at once all arrive (`LiveStreamsTest`).

**Evaluation set**

- `datasets/eval/<lecture>.json`: each item has the question, the lecture position at which it is asked, the time range of the answer when there is one, and the expected outcome (`ANSWERED` or `NOT_COVERED`). For the MIT lecture: 30 questions asked one minute after their answer, 26 of them asked again two minutes before it (`-early`), and 8 off-topic questions.
- `RetrievalEvaluationTest` (in `qa.internal`, to drive `AnswerGenerator` at each item's position) replays the whole lecture at once, then searches and answers each item at its own position: every search only sees what was said by then, so the candidates are those of a live question.
- Metrics: hit@k (a candidate overlapping the answer span is among the first k) and MRR (mean reciprocal rank of the first such candidate); answers by expected outcome, and whether they cite the annotated span; the distance of the nearest chunk, to calibrate `max-distance`. The test fails if a question asked before its answer retrieves or cites it.
- The test writes `docs/eval-results.md`, so every change to chunking, prompts or `top-k` shows up as a before/after in the Git history. `-Deval.answers=false` measures retrieval only, with no chat call, and updates only its row of the chunk size table: `-Dasktheclass.chunking.target-tokens=150` compares chunk sizes.

**Transcription evaluation (milestone 7)**

- The audio of the MIT lecture is transcribed once, in pieces cut the same way as the panel's, and saved as a `.vtt` next to the human captions (`datasets/lectures/mit-15773-sp24-lec06-embeddings.transcribed.vtt`, under the same CC BY-NC-SA 4.0 license). The audio itself is not committed. Extracting the audio track from the video uses `ffmpeg` on the developer's machine, outside the build.
- Word error rate of the transcription against the human captions, overall and on the glossary terms, with and without the glossary in the prompt.
- `RetrievalEvaluationTest` runs again on the transcribed lecture (the same questions and answer spans), so `docs/eval-results.md` shows what transcription errors cost retrieval and answers.
- The same test, with the topic in the answer prompt and without it: the topic only enters the answer prompt if the questions asked before their answer stay "not covered yet".

Automated tests use a stub `TranscriptionModel`: posting pieces creates segments at their offsets, a piece sent twice or for a replayed or finished lecture answers `409` without calling the model, an empty transcription creates nothing, a model failure answers `502` and the piece can be sent again, and the model, the language, the glossary and the previous text reach the transcription request. An Ogg file encoded by the panel in Edge (`src/test/resources/audio/tone-1s.ogg`) checks that the backend reads the duration the browser writes.

## Implementation roadmap

Eight milestones in sequence; each ends with something demonstrable and a tagged commit. AI only enters in milestone 3, after the data flow is tested. Milestone 7 brings live audio forward from V3 (ADR 0012).

1. **Skeleton**: generated project, `docker-compose` with pgvector (two databases), Flyway with `V1`, `ModularityTest` passing, CI on GitHub Actions.
   - Done when: `./mvnw verify` passes in CI with Testcontainers.
2. **Simulated lecture, no AI**: `lecture`, `simulator` and `ingestion`: `.vtt` parser, replay with speed and `ReplayPacer`, lecture clock persisted in `lecture.position_ms`, chunker with token counting, Modulith event registry (`V2`).
   - Done when: a real `.vtt` becomes chunks in the database with correct timestamps, in an integration test. Covered by `SimulatedLectureTest`, which replays both the synthetic sample and the MIT lecture of the dataset.
3. **Vector search**: `retrieval`: Spring AI dependencies, `chunk_embedding`, asynchronous `ChunkIndexer`, `ChunkSearch` with exact search per lecture (ADR 0009), the position filter and the recent-speech candidate.
   - Done when: a test proves a future span is never returned, and that recent speech is. Covered by `ChunkSearchTest`; removing the position filter makes it fail.
4. **Questions with RAG**: `qa`: prompt with numbered candidates, SSE streaming, timestamp citations, "not covered yet" short-circuit, reconnect without a second model call.
   - Done when: a question sent from an `.http` file gets a streamed answer with clickable citations.
5. **Block summaries**: `summary`: trigger on 10-minute boundaries and a final summary on `LectureFinished`.
   - Done when: the MIT lecture (1 h 18 min) produces 8 summaries: 7 full blocks while it plays and the partial last one when it finishes.
6. **Evaluation, floating panel and README**: 20 to 30 questions, `RetrievalEvaluationTest`, chunk size comparison, `max-distance` calibration, the floating panel with the summary stream, ADRs and screenshots of the panel.
   - Done when: the README shows the hit@k and MRR table, screenshots of the panel answering with a citation and listing summaries, and the steps to run with and without a key. The demo GIF moved to milestone 7, so it shows the panel listening to the video rather than replaying its captions.
   - Chunk size: 250 tokens kept after the evaluation (150: MRR 0.759, 250: 0.786, 400: 0.804); 400 is ahead by one question out of 30 and sends 60% more text to the chat model per answer.
7. **Live audio**: `transcription` module and `POST /lectures/{id}/audio`, tab or microphone capture in the panel with pieces cut at pauses, lecture `topic` and `glossary` (`V9`), the transcript endpoint and the panel's listening aids (level meter, transcript tab, quoted citations, guided start), the transcription evaluation and the demo GIF (ADR 0012).
   - Done when: with the MIT lecture playing in a browser tab, the panel listens to it and answers a question with a citation that opens the video at the right minute, shown in the README's demo GIF; `docs/eval-results.md` reports the word error rate of the transcription and hit@k on the transcribed lecture.
8. **Suggested questions**: `suggestion` module (`V10`), one round per 3-minute window triggered by `ChunkCreated`, structured output with cited spans, repeats dropped by embedding, the stream and feedback endpoints, and the panel's Suggestions tab with pop-ups, "Ask AskTheClass", "Copy" and feedback (ADR 0014).
   - Done when: the MIT lecture, replayed, gets up to 2 questions per window, each citing a span of its own window, and the panel pops up a new one and lets the student ask it, copy it, rate it and hide it. The first replay made 25 rounds and 43 questions.

## Recorded decisions and open points

Each decision below is a short ADR in `docs/adr/`. Open points do not block the start.

| ADR | Decision | Reason |
| --- | --- | --- |
| [0001](adr/0001-java-only.md) | Everything in Java, no Python service | Focus on backend with applied AI; classic NLP comes later if needed |
| [0002](adr/0002-modular-monolith.md) | Modular monolith with Spring Modulith | Clear boundaries without the operational cost of microservices |
| [0003](adr/0003-in-memory-events.md) | Spring in-memory events in the MVP, no Kafka | One process; Modulith records unprocessed events and allows switching to Kafka later |
| [0004](adr/0004-own-chunk-tables.md) | Own chunk tables instead of Spring AI's `PgVectorStore`, split by owner (`chunk` in ingestion, `chunk_embedding` in retrieval) | Control of the schema and of the lecture-position filter, the core domain rule; each table has one owner |
| [0005](adr/0005-vtt-simulated-lecture.md) | `.vtt` captions simulate the live lecture | Test real time without transcription cost |
| [0006](adr/0006-grounded-cited-answers.md) | Answers only from retrieved spans, citations mandatory | Less hallucination; the student can verify the answer |
| [0007](adr/0007-notebooks-exploration-only.md) | Python Jupyter notebooks only for exploration and analysis, in `notebooks/` | Uses Python's NLP tooling to measure and decide without putting Python in the runtime (keeps ADR 0001) |
| [0008](adr/0008-floating-panel.md) | A floating panel (static page, Document Picture-in-Picture) is the MVP's only frontend | Shows the product beside the video without a frontend build or framework |
| [0009](adr/0009-exact-search-per-lecture.md) | Exact vector search per lecture, no HNSW index | The lecture and position filter makes an approximate index unreliable, and one lecture is small enough to search exactly |
| [0010](adr/0010-chunk-buffer-cache.md) | The chunker keeps the open chunk in memory as a cache of the stored segments, rebuilt when it falls out of step | Rebuilding on every segment costs about 600 times more for a real lecture; the stored segments stay the source of truth |
| [0011](adr/0011-model-decides-not-covered.md) | The chat model decides "not covered yet"; `max-distance` only pre-filters | Distances of "covered" and "said in two minutes" overlap, so no threshold separates them |
| [0012](adr/0012-live-audio-from-a-tab.md) | Live audio: the panel captures a tab in pieces cut at pauses, the backend transcribes them into `EXTERNAL` segments (milestone 7) | Reuses the existing feed with no new dependency; streaming transcription and a Chrome extension stay in V3 |
| [0013](adr/0013-openapi-with-springdoc.md) | OpenAPI description and Swagger UI generated by springdoc | A browsable, always current API reference; the spec's table stays as the overview |
| [0014](adr/0014-suggested-questions.md) | Suggested questions: one round per 3-minute window, claimed before the model call, structured output citing 30-second spans, repeats dropped by embedding (milestone 8) | Close enough to the moment to ask, about 25 calls an hour, and never the same question twice |

**Open points**

- [x] Dataset lecture: MIT OCW 15.773 Hands-On Deep Learning (Spring 2024), lecture 6, "Deep Learning for Natural Language – Embeddings", human-made captions under CC BY-NC-SA 4.0 (attribution in `datasets/README.md`). YouTube auto-captions were avoided: they repeat each line across consecutive cues and would need de-duplication in `VttParser`.
- [x] Vector search with a selective filter: exact search per lecture, no HNSW index (ADR 0009). A search across many lectures would bring back HNSW with pgvector's iterative index scans.
- [ ] Hybrid search: does adding keyword search (Postgres full-text) to the embeddings help with exact technical terms? In the retrieval experiments it found 2 more of 30 answers in the top 3. The evaluation misses 3 of 30 in the top 5 (see `docs/eval-results.md`); measure hybrid search on the same set before adopting it.
- [ ] Conversation context: include the same student's last questions in the prompt, or keep every question independent in the MVP.
- [ ] Idempotency of listeners: confirm how the Modulith event registry redelivers and cover it with a test.
- [x] Floating panel and the video player: the replay keeps the wall clock, so it drifts from the video when the video is paused. Live audio (milestone 7) uses the captured audio time instead, which matches the video while it plays at normal speed.
- [x] Transcription model: OpenAI `gpt-transcribe`, US$ 0.0045 per minute, allowed in the OpenAI project. It returns text without timestamps (`verbose_json` is refused), so each audio piece is one segment. On a 16-second synthesized piece it took 1.1 to 1.6 seconds, followed the glossary's spelling, and returned empty text for silence (ADR 0012). `whisper-1` and the `gpt-4o-*-transcribe` models shut down on 2027-02-26.
- [ ] Glossary as `keywords`: `gpt-transcribe` has a `keywords` parameter that Spring AI 2.1 does not expose, so the glossary goes in the prompt. Send `keywords` through the OpenAI SDK only if the transcription evaluation shows glossary terms still misspelled.
- [ ] Topic in the answer prompt: adopt it only if the evaluation shows questions asked before their answer stay "not covered yet" with it (ADR 0012).
- [ ] Video paused, sought or played faster while the panel listens: the lecture clock is the captured audio time, so every later citation shifts by the difference. Two fixes are recorded, not built: leave digital silence (exact zeros, which a paused tab sends) out of the clock, so pausing needs nothing from the student; and a "Sync" button where the student types the video's time, which covers seeking forward and other speeds. Seeking back cannot be synced, because the lecture clock never goes back.
- [ ] Transcription slower than real time: unlikely with Opus pieces, which took 0.9 to 3.1 seconds on a slow connection where WAV pieces took 13 to more than 20 (ADR 0012); if the backlog keeps growing on a real lecture, drop pieces or tell the student.
- [ ] Global and time-based questions ("what have we covered so far?", "what did the professor say at the end?") do poorly with top-k chunks: in the milestone 4 smoke test, the second one cited 01:04:56 for a lecture that ended at 01:17:35. Consider sending the closed block summaries, or the last spans, as extra context.
- [ ] Suggested questions arrive after the chunk that closes past their window, 1 to 2 minutes of speech later. A trigger on the segments would bring them sooner, at the cost of a new event; decide once the panel is used on a live lecture.
- [ ] Restart during a live lecture: the chunker rebuilds its buffer from `transcript_segment`, but a replay thread does not resume, so a replayed lecture stays `LIVE` and, being `REPLAY`, cannot be finished through the API. Acceptable in the MVP, or resume or finish such lectures at startup.

## References

Official documentation of the project's libraries and the base reading for the LLM and NLP concepts it applies.

### Libraries and tools

| Item | Reference | Where it is used |
| --- | --- | --- |
| Spring Boot | [Documentation](https://docs.spring.io/spring-boot/) · [Spring Initializr](https://start.spring.io) | Project base, Web MVC, SSE, Actuator |
| Spring AI | [Reference guide](https://docs.spring.io/spring-ai/reference/) | `ChatClient`, `EmbeddingModel`, prompt templates, OpenAI and Ollama starters |
| Spring Modulith | [Reference guide](https://docs.spring.io/spring-modulith/reference/) | Module boundaries, events, `Scenario` in tests |
| pgvector | [Repository and documentation](https://github.com/pgvector/pgvector) | `vector` type and `<=>` cosine distance |
| PostgreSQL full-text search | [Documentation](https://www.postgresql.org/docs/current/textsearch.html) | Hybrid search (open point) |
| Flyway | [Repository](https://github.com/flyway/flyway) | Schema migrations |
| JTokkit | [Repository](https://github.com/knuddelsgmbh/jtokkit) | Token counting in the chunker and the answer prompt |
| Testcontainers | [PostgreSQL module](https://java.testcontainers.org/modules/databases/postgres/) | Integration tests with the `pgvector/pgvector` image |
| OpenAI API | [Embeddings guide](https://platform.openai.com/docs/guides/embeddings) · [Pricing](https://developers.openai.com/api/docs/pricing) | Chat and `text-embedding-3-small` |
| Ollama | [Site](https://ollama.com) | Local models in the `local` profile |
| WebVTT | [W3C specification](https://www.w3.org/TR/webvtt1/) | Caption format read by `VttParser` |
| Server-Sent Events | [HTML specification](https://html.spec.whatwg.org/multipage/server-sent-events.html) | Answer stream |
| Problem Details | [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) | API error format |
| Document Picture-in-Picture | [MDN guide](https://developer.mozilla.org/en-US/docs/Web/API/Document_Picture-in-Picture_API) | Always-on-top window of the floating panel |

### Topic guides per technology

Pages specific to RAG, embeddings and vector search in Spring and PostgreSQL, in the order the roadmap uses them.

| Technology | Guide | Milestone |
| --- | --- | --- |
| Spring Boot | [Testcontainers in Spring Boot](https://docs.spring.io/spring-boot/reference/testing/testcontainers.html) | 1. Skeleton |
| Spring Modulith | [Events between modules](https://docs.spring.io/spring-modulith/reference/events.html) | 2. Simulated lecture |
| Spring AI | [Embedding Models](https://docs.spring.io/spring-ai/reference/api/embeddings.html) | 3. Vector search |
| Spring AI | [PGvector Vector Store](https://docs.spring.io/spring-ai/reference/api/vectordbs/pgvector.html) | 3. Vector search (comparison with the own tables of ADR 0004) |
| PostgreSQL / pgvector | [HNSW](https://github.com/pgvector/pgvector#hnsw) · [Filtering](https://github.com/pgvector/pgvector#filtering) · [Iterative Index Scans](https://github.com/pgvector/pgvector#iterative-index-scans) | 3. Vector search: why the MVP searches exactly (ADR 0009) |
| PostgreSQL / pgvector | [Hybrid Search](https://github.com/pgvector/pgvector#hybrid-search) | Open point: hybrid search |
| Spring AI | [Retrieval Augmented Generation](https://docs.spring.io/spring-ai/reference/api/retrieval-augmented-generation.html) | 4. Questions with RAG |
| Spring AI | [ChatClient API](https://docs.spring.io/spring-ai/reference/api/chatclient.html) (includes `stream()`) | 4. Questions with RAG |
| Spring Framework | [Async requests and SSE in Spring MVC](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-ann-async.html) | 4. Answer stream |

### LLM and NLP concepts

| Concept | Base reading | Where it applies |
| --- | --- | --- |
| Transformers and attention | [Vaswani et al., 2017: Attention Is All You Need](https://arxiv.org/abs/1706.03762) | Architecture of the chat and embedding models used |
| Sentence embeddings | [Reimers and Gurevych, 2019: Sentence-BERT](https://arxiv.org/abs/1908.10084) | Why similar spans end up close in vector space |
| RAG (Retrieval-Augmented Generation) | [Lewis et al., 2020](https://arxiv.org/abs/2005.11401) | Question flow: retrieve spans, then generate |
| Approximate search with HNSW | [Malkov and Yashunin, 2016](https://arxiv.org/abs/1603.09320) | Why an approximate index fits poorly with a per-lecture filter (ADR 0009) |
| Position of spans in the prompt | [Liu et al., 2023: Lost in the Middle](https://arxiv.org/abs/2307.03172) | Order of candidates in `PromptBuilder` and choice of `top-k` |
| RAG evaluation | [Es et al., 2023: RAGAS](https://arxiv.org/abs/2309.15217) | Ideas to measure answer faithfulness beyond hit@k and MRR |
| Prompt engineering | [Anthropic guide](https://docs.claude.com/en/docs/build-with-claude/prompt-engineering/overview) | System prompt of the QA and block summary |

### Lecture sources for the dataset

- [Stanford CS224N: Natural Language Processing with Deep Learning](https://web.stanford.edu/class/cs224n/)
- [MIT OpenCourseWare](https://ocw.mit.edu)

Check the license of each video and caption before committing a `.vtt` to the repository.
