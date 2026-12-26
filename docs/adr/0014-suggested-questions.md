# 0014. Suggested questions per window of lecture

- Status: Accepted
- Date: 2026-12-25

## Context

A student following a lecture live often knows something is unclear only once the moment to ask has passed, or cannot phrase it. The panel already answers what the student asks from what was said; it could also propose questions worth asking the lecturer about what was just said, with the minute that prompted them. They have to keep the core rule (only what was already said), stay cheap on a US$ 5 limit, never repeat themselves over a lecture, and not interrupt the student every few seconds.

Options for when to suggest:

1. **One call per chunk.** Close to what was said, but about 35 calls an hour, and chunks of a sparse lecture are far apart.
2. **With the block summary, every 10 minutes.** About 6 calls an hour, but a question arrives up to 10 minutes after its moment, too late to ask.
3. **Only on demand**, from a button. No cost when nobody asks, but nothing appears by itself.
4. **One round per fixed window of 3 minutes.** About 25 calls an hour; a question arrives within a chunk of the end of its window.

## Decision

Option 4, in a new `suggestion` module. The window length, the questions per round (2) and the repeat distance are settings.

- **Trigger:** `ChunkCreated`, like the block summaries. A chunk that ends past a window's end means everything said in the window is stored. Every window it passes with no round yet gets one, so a chunk that spans two windows leaves no gap.
- **Claim first:** a round inserts its `suggestion_round` row before calling the model, with the window as primary key. An event delivered twice, or two triggers at once, never call the model twice for one window; a window with no speech is claimed with no call. The row keeps the model and token counts, so the cost is known even for rounds that suggest nothing.
- **Spans:** the window's segments are grouped into numbered spans of about 30 seconds. The model cites one span per question by id, as the answers cite chunks; an id the prompt did not have is dropped. A question can only cite its own window, so it never cites what the lecturer has not said yet.
- **Structured output:** `ChatClient...responseEntity(ModelReply.class)`: Spring AI sends the JSON schema of a small record and parses the reply into it, and the response keeps the token usage. A reply that does not parse is logged and the round ends with no questions.
- **Context:** the lecture topic and the latest block summary help the model read the window; the prompt says not to ask about them. The glossary is left out: it lists terms that may not have been said yet.
- **No repeats:** the last 10 questions go in the prompt, and each new question is embedded with the existing embedding model and dropped when it is within cosine distance 0.2 of a question already suggested for the lecture. The check runs with pgvector inside the transaction that inserts, so two questions of one round are compared too. That transaction takes a Postgres advisory lock for the lecture first: two rounds of one lecture can call the model at the same time, and the one that stores second waits and compares its questions with those of the first. The prompt of a round can still miss the questions of a round running beside it; the check after the call is what keeps repeats out.
- **Panel:** a Suggestions tab lists the questions; a new one pops up above the question field for 20 seconds, at most once every 2 minutes, unless pop-ups are turned off (kept in `localStorage`). A card can be asked to AskTheClass through the existing questions API ("not covered yet" turns it into "a good one to ask the lecturer"), copied to the lecture's chat, rated useful or not, or hidden.

## Consequences

- A replay of the MIT lecture (77 minutes) made 25 rounds and 43 questions with `gpt-6-luna`: about 1,500 prompt and 340 completion tokens per round, reasoning included. The questions were specific to their window, such as "What Euclidean distance do two distinct one-hot vectors have here, and why is it the same regardless of which words they represent?".
- A question arrives after the chunk that closes past its window, 1 to 2 minutes of speech later at 250 tokens per chunk.
- The model chose only `CLARIFY` and `DEEPER` on that lecture; the kinds are a label, and nothing depends on them.
- A model failure loses the round: the window stays claimed. Retrying would need a status on the round.
- The student's feedback is stored per suggestion, not per student: the MVP has one student per lecture in practice. The 👍 rate is the measure of quality for now.
- Later: mark a suggestion once the lecture answers it ("covered at 00:12:30"), using the embedding already stored, and a "Suggest questions now" button. The browser extension (V3) can draw the same cards over the video player.
