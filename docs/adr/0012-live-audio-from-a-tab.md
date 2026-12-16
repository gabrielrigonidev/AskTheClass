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

- **Capture, in the panel:** `getDisplayMedia` with the tab's audio (the student picks the video tab and keeps "share tab audio" on), or `getUserMedia` for a microphone in a room. Tab audio is clean, so the processing meant for calls (echo cancellation, noise suppression, gain control) is turned off. An `AudioWorklet` reads the audio as 16 kHz mono PCM.
- **Pieces:** about 15 seconds each, cut at a pause between 10 and 20 seconds, so no word is split and pieces need no overlap. A piece with no speech, measured by its signal level, is not sent: silence is billed like speech, and transcription models can invent sentences in it. Each piece is sent with its offset from the start of the capture, one at a time and in order.
- **Format: Opus in Ogg.** The panel encodes each piece with the browser's WebCodecs `AudioEncoder` at 24 kbit/s, about 45 KB for 15 seconds against 480 KB as 16-bit WAV, and writes the Ogg pages itself. Where the browser has no Opus encoder, the piece is sent as WAV. The backend reads the duration from the file: the WAV header, or the granule position of the last Ogg page. Both are a few dozen lines, with no library.
- **Model: OpenAI `gpt-transcribe`**, the model OpenAI recommends for recorded speech, at US$ 0.0045 per minute of audio. `whisper-1`, `gpt-4o-transcribe` and `gpt-4o-mini-transcribe` shut down on 2027-02-26, and `gpt-live-transcribe` (US$ 0.017 per minute) belongs to the streaming session of option 2.
- **Transcription, in a new `transcription` module:** `POST /lectures/{id}/audio` calls Spring AI's `TranscriptionModel` with the configured language and a prompt made of the lecture's glossary and the end of the previous piece's text, so technical terms are spelled consistently. `gpt-transcribe` returns text with no timestamps, so each piece becomes one `Segment`, from its offset to its offset plus its duration. The segments go through `SegmentIngestionService.ingest` with the `EXTERNAL` feed, and the rest of the system works unchanged.
- **No model call inside a transaction**, as everywhere else: the piece is transcribed first, then ingested. A piece that starts before the lecture clock was sent already: it is refused with `409` before it is transcribed, so a piece sent twice is never stored twice.
- **The audio is never stored**, only its text.
- **No new dependency:** the OpenAI starter already ships the transcription model; it is switched on with `spring.ai.model.audio.transcription`.

The lecture also gets an optional `topic` (one or two sentences) and `glossary` (terms), set before it starts. The glossary is used where it helps most, in the transcription prompt. The topic frames the block summaries. In answers it may only help interpret a question, never be a source or a citation, and it enters the answer prompt only if the evaluation shows that questions asked before their answer stay "not covered yet" with it.

## Consequences

- The lecture clock is the captured audio time. It matches the video while the video plays from its start at normal speed; pausing, seeking or changing the speed shifts every later citation by the difference (an open point in the spec).
- A page whose sound output is only silence makes Chromium swap the sound card for a timer, which falls behind when the page is in a background tab, and the capture then loses audio. In the first manual test, with the panel's tab behind the video, citations were two minutes late after eight minutes of lecture. Measured on a real tab capture in Edge, the panel heard 87% of the audio after 75 seconds. The panel now plays an inaudible constant (1e-5) to keep the sound card, and the same measurement stayed at 99.9%.
- Speech becomes text when its piece ends plus the transcription time: up to about 20 seconds after it is said. Recent speech covers what is transcribed but not yet chunked; nothing covers what is not transcribed yet.
- Measured before implementation, on a 16-second piece of synthesized lecture speech: `gpt-transcribe` took 1.1 to 1.6 seconds (4.7 on the first call), wrote every technical term correctly and followed the glossary's spelling (`word2vec`, not `Word2Vec`); 5 seconds of silence returned empty text, with or without a prompt; `language` was accepted, and `verbose_json` was refused.
- Measured during implementation, on this project's development connection (47 to 156 KB/s upload): a 15-second WAV piece took 13 to more than 20 seconds to come back, mostly upload, so the queue would fall behind on a slow connection. As Opus, the same pieces took 0.9 to 3.1 seconds (5.7 on the first call). With a minute of synthesized lecture speech played through the microphone and the tab capture paths in headless Edge, all five pieces were transcribed word for word, and the answer to a question cited the right minute.
- Headless Chromium returns a fake source from `getDisplayMedia`, so real tab audio is checked by hand; the automated browser check feeds recorded speech as the fake source through both capture paths.
- One segment per piece makes timestamps as precise as a piece, about 15 seconds. A chunk already spans one to two minutes, so a citation moves by at most one piece.
- Transcription is billed per minute of audio and becomes the largest cost per lecture: about US$ 0.35 for the 78-minute MIT lecture, less the skipped silences.
- Spring AI 2.1's transcription options have no `keywords`, the `gpt-transcribe` parameter meant for a glossary, so the glossary goes in the prompt. If the evaluation shows glossary terms still misspelled, the OpenAI SDK (already on the classpath through Spring AI) can send `keywords` directly.
- Tab audio capture works in Chromium browsers (Chrome, Edge). The `local` profile has no transcription model, so the audio endpoint answers that it is not available.
- If transcribing a piece takes longer than the piece lasts, the backlog grows; the panel shows how far behind the text is.
- The human captions of the MIT lecture become a reference: the transcription can be measured (word error rate), and the evaluation questions can be run on the transcribed lecture to show what transcription errors cost the answers.
- The streaming transcription session (option 2) and the extension (option 3) stay in V3.
