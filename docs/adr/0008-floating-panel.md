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
- The panel follows the lecture clock, not the video. Unless the replay is paced by the player (an open point), pausing the video makes them drift apart.
- In V3, the same panel can move into a Chrome extension side panel that captures the tab's audio and posts segments with the `EXTERNAL` feed.
