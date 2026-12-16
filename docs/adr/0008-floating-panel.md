# 0008. A floating panel is the MVP's only frontend

- Status: Accepted
- Date: 2026-12-15

## Context

The MVP is a backend exercised with `.http` files, but the product is used while watching a lecture: a student needs to see answers and summaries without leaving the video. A demo of that also shows the project far better than request files. A full frontend, with a framework, a build and its own deployment, would take time away from the backend and the AI, which are the focus.

## Decision

Milestone 6 adds a floating panel: a static page (HTML, CSS and plain JavaScript) served by the application under `/panel/`, with no framework and no build step. It opens an always-on-top window through the Document Picture-in-Picture API, so it stays beside the video. It uses only the public API: the lecture clock, questions with their SSE answer stream, and one new SSE stream of block summaries (`GET /lectures/{id}/summaries/stream`).

## Consequences

- No new Maven dependency and no Node toolchain: the panel ships inside the same jar.
- Document Picture-in-Picture only works in Chromium browsers (Chrome, Edge); elsewhere the panel opens as a normal small window.
- During a replay, the panel follows the lecture clock, not the video: pausing the video makes them drift apart. Live audio (milestone 7) removes the drift, because the lecture clock is then the captured audio.
- Milestone 7 makes the panel capture the audio of the video tab and send it to be transcribed (ADR 0012). A Chrome extension side panel stays in V3.
