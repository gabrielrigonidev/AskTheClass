# 0013. OpenAPI description and Swagger UI with springdoc

- Status: Accepted
- Date: 2026-12-16

## Context

The API was documented in the spec's table and exercised with `.http` files. Someone who opens the running application, or reviews the project, has no browsable reference of its endpoints, request bodies, statuses and errors, and no way to try them without an HTTP client. Writing an OpenAPI file by hand would drift from the code.

## Decision

Add `springdoc-openapi-starter-webmvc-ui` 3.3, the line built for Spring Boot 4.2. It generates the OpenAPI 3.1 description from the controllers at `/v3/api-docs` and serves Swagger UI at `/swagger-ui.html`.

- Only the application's routes are described (`/lectures/**`, `/questions/**`): not Actuator, not the panel.
- The overview, the tags in workflow order (Lectures, Replay, Segments, Questions, Summaries) and the error responses are set in one configuration class. Every operation documents `400` and, when it takes an id, `404`; every 4xx response has the Problem Details body.
- Each controller documents its operations with `@Tag`, `@Operation` and the statuses that differ from `200` (`201`, `202`, `204`, `409`). These annotations replace the methods' Javadoc, so each operation is described once.
- The two server-sent event streams declare `text/event-stream` with the type of each event (`Token`, `Citations`, `Done` for answers; `BlockSummary` for summaries), instead of Spring's `ServerSentEvent` wrapper.
- `OpenApiTest` checks that every route is described, with its statuses, errors and stream types, and that Swagger UI is served.

## Consequences

- The reference is generated from the code and cannot drift from it; the spec's table stays as the overview.
- Swagger UI shows an answer stream only when it closes, and cannot follow the summary stream, which stays open. The descriptions point to `EventSource`, `curl -N` and the panel.
- Spring AI brings `swagger-annotations-jakarta` 2.2, a copy of the annotations that springdoc's swagger-core 3 cannot use (`NoSuchMethodError` on `Schema.$dynamicRef`). It is excluded from the Spring AI starters and `swagger-annotations` is pinned to 3.0 in dependency management. A real run with OpenAI (embeddings, a streamed answer and the block summaries of the MIT lecture) works with it.
- The UI and the description are public, like the rest of the API: the MVP has no authentication. A deployment can switch them off with `springdoc.api-docs.enabled` and `springdoc.swagger-ui.enabled`.
- The jar grows by the Swagger UI assets (about 5 MB).
