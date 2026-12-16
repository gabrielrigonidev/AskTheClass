# 0012. Live audio: the panel captures a tab and the backend transcribes it

- Status: Accepted
- Date: 2026-12-16

## Context

The MVP replays a lecture from its caption file (ADR 0005). That tests the real-time rules without transcription cost, but the product is meant to listen to a lecture, and a demo where the panel only reads a caption file convinces less than one where it follows the video playing beside it. Ingestion already accepts segments from outside the simulator through `POST /lectures/{id}/segments` and the `EXTERNAL` feed, so what is missing is turning audio into timed segments.

Options considered:

1. **Pieces of audio from the browser, transcribed by the backend.** The panel captures the audio, cuts it into pieces of a few seconds and posts them; the backend transcribes each with Spring AI's `TranscriptionModel` and ingests the text. Simple, and it reuses the `EXTERNAL` feed. Text exists about 15 to 20 seconds after it is spoken.
2. **A streaming transcription session (OpenAI Realtime API over WebSocket).** Text in 1 to 2 seconds, but the backend must proxy a long-lived audio stream, manage sessions and reconnects, and handle partial transcripts that change.
3. **A Chrome extension side panel with `tabCapture`.** Captures without asking each time, but adds a second codebase, permissions and packaging.
4. **Local Whisper.** No cost per minute, but it needs Python or a native binary next to the application (against ADR 0001) and several gigabytes of models.

## Decision

Option 1, as milestone 7, brought forward from V3.

- **Capture, in the panel:** `getDisplayMedia` with the tab's audio (the student picks the video tab and keeps "share tab audio" on), or `getUserMedia` for a microphone in a room. An `AudioWorklet` reads the audio as 16 kHz mono PCM.
- **Pieces:** about 15 seconds each, cut at a pause between 10 and 20 seconds, so no word is split and pieces need no overlap. A piece with no speech, measured by its signal level, is not sent: transcription models tend to invent sentences in silence. Each piece is sent as WAV with its offset from the start of the capture, one at a time and in order.
- **Transcription, in a new `transcription` module:** `POST /lectures/{id}/audio` calls the `TranscriptionModel` with a prompt made of the lecture's glossary and the end of the previous piece's text, so technical terms are spelled consistently. Each segment the model times becomes a `Segment` shifted by the piece's offset; if the model returns no timestamps, the whole piece is one segment. The segments go through `SegmentIngestionService.ingest` with the `EXTERNAL` feed, and the rest of the system works unchanged.
- **No model call inside a transaction**, as everywhere else: the piece is transcribed first, then ingested.
- **The audio is never stored**, only its text.
- **No new dependency:** the OpenAI starter already ships the transcription model; it is switched on with `spring.ai.model.audio.transcription`.

The lecture also gets an optional `topic` (one or two sentences) and `glossary` (terms), set before it starts. The glossary is used where it helps most, in the transcription prompt. The topic frames the block summaries. In answers it may only help interpret a question, never be a source or a citation, and it enters the answer prompt only if the evaluation shows that questions asked before their answer stay "not covered yet" with it.

## Consequences

- The panel follows the video by construction, pauses included: the lecture clock is the captured audio time.
- About 15 to 20 seconds pass between speech and its text. Recent speech covers what is transcribed but not yet chunked; nothing covers what is not transcribed yet.
- Transcription is billed per minute of audio and becomes the largest cost per lecture. The model and its price are confirmed before implementation.
- Tab audio capture works in Chromium browsers (Chrome, Edge). The `local` profile has no transcription model, so the audio endpoint answers that it is not available.
- If transcribing a piece takes longer than the piece lasts, the backlog grows; the panel shows how far behind the text is.
- The human captions of the MIT lecture become a reference: the transcription can be measured (word error rate), and the evaluation questions can be run on the transcribed lecture to show what transcription errors cost the answers.
- The streaming transcription session (option 2) and the extension (option 3) stay in V3.
