# AskTheClass

Spring Boot backend that replays a recorded lecture as if it were live and answers student questions only with what the lecturer has already said, citing the minute. The full spec is [`docs/architecture.md`](docs/architecture.md); decisions are in [`docs/adr/`](docs/adr/).

## Work rules

1. Implement one roadmap milestone at a time, in order. At the end of each milestone, run `./mvnw verify`, check its "Done when" criterion and stop for review before the next one.
2. Use only the dependencies in the spec's "Stack and dependencies" section. A new dependency needs a justification and an ADR in `docs/adr/`.
3. Follow the recorded decisions: no JPA, no Kafka, no Python service, own chunk tables (`chunk` owned by ingestion, `chunk_embedding` owned by retrieval).
4. Do not implement anything marked V2 or V3. Milestone 7 (live audio, ADR 0012) was brought forward from V3, and milestone 8 (suggested questions, ADR 0014) was added after it; both are part of the roadmap.
5. On open points, ask before deciding.
6. Automated tests never call OpenAI: use the `test` profile with stubs.
7. Never store keys in the repository; the key comes from `OPENAI_API_KEY`.
8. Do not change `notebooks/` or port code from it without an explicit request. Notebooks are exploration; what matters for the product becomes a parameter in `application.yml`, an ADR or a chart in the README.
9. Everything in the repository is in English: code, comments, docs, ADRs, README and commit messages.
10. Code, comments, configuration and tests never refer to the project's planning labels (ADR numbers, milestones, V2 or V3): they explain themselves. Those labels belong in `docs/` and the README.

## Commits

The user makes every commit. Claude does not run `git commit` or `git push`; it proposes the commits instead.

- A few commits per piece of work, each one coherent (for example code and tests, docs, README), to keep the history clean. Never split one file across commits.
- Messages in English with a Conventional Commits type: `feat`, `fix`, `perf`, `refactor`, `docs`, `test`, `build`, `ci`, `chore`. Optional scope with the module name, e.g. `feat(ingestion): ...`.
- At the end of a piece of work, list the commits in order: the paths to stage and the message for each.

## Commands

- `docker compose up -d`: starts Postgres with pgvector (`--profile ollama` also starts Ollama).
- `./mvnw verify`: build and all tests except the evaluation (Surefire excludes the `eval` tag).
- `./mvnw test -Dgroups=eval`: runs the evaluation with the real key.
- `./mvnw spring-boot:run`: runs with OpenAI; needs `OPENAI_API_KEY` in the environment.
- `./mvnw spring-boot:run -Dspring-boot.run.profiles=local`: runs with no key, using Ollama.

On Windows, use `./mvnw` from Git Bash or `.\mvnw.cmd` from PowerShell. Integration tests need Docker running (Testcontainers).

## Module layout

Packages by business module under `com.asktheclass`: `lecture`, `simulator`, `ingestion`, `retrieval`, `summary`, `qa`, `shared`, `transcription` from milestone 7 and `suggestion` from milestone 8. Each module exposes its public API and events at the package root and hides everything else in `internal`. `ModularityTest` fails the build on a boundary violation.
