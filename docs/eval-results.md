# Evaluation results

Written by `RetrievalEvaluationTest` (`./mvnw test -Dgroups=eval`, with `OPENAI_API_KEY`) on 2026-12-16.

- Lecture: MIT 15.773 lecture 6, "Deep Learning for Natural Language: Embeddings" (1 h 18 min).
- Questions: [`datasets/eval/mit-15773-sp24-lec06-embeddings.json`](../datasets/eval/mit-15773-sp24-lec06-embeddings.json). 30 questions with the span that answers them annotated, each asked one minute after that span ends; 26 of them asked again two minutes before the span starts, when the lecture has not covered them yet; 8 off-topic questions asked at the end.
- Models: `text-embedding-3-small` for embeddings, `gpt-6-luna` for answers. Top-k 5, `max-distance` 0.75, recent speech up to 600 tokens.

## Retrieval

Questions asked after their answer. A hit is a retrieved span (stored chunk or recent speech) that overlaps the annotated answer; hit@k counts questions with a hit among the first k candidates, MRR averages 1/rank of the first hit.

| Chunk size (tokens) | Chunks in the lecture | hit@1 | hit@3 | hit@5 | MRR |
| --- | --- | --- | --- | --- | --- |
<!-- retrieval-rows:start -->
| 150 | 134 | 0.67 (20/30) | 0.83 (25/30) | 0.90 (27/30) | 0.759 |
| 250 | 73 | 0.70 (21/30) | 0.87 (26/30) | 0.90 (27/30) | 0.786 |
| 400 | 44 | 0.73 (22/30) | 0.87 (26/30) | 0.93 (28/30) | 0.804 |
<!-- retrieval-rows:end -->

Questions asked before their answer never retrieved it: 26 of 26 had no overlapping candidate.

## Answers

Chunk size 250. The chat model sees the candidates and replies `NOT_COVERED` when they do not answer the question (ADR 0011).

| Questions | Expected | Answered | Answered citing the annotated span | Not covered | Failed |
| --- | --- | --- | --- | --- | --- |
| Asked after the answer (30) | answered | 27 | 27 | 3 | 0 |
| Asked before the answer (26) | not covered | 5 | 0 | 21 | 0 |
| Off-topic (8) | not covered | 0 | 0 | 8 | 0 |

4 questions were answered "not covered yet" by the `max-distance` pre-filter, with no chat call. Median time from question to stored answer: 2033 ms.

## `max-distance` calibration

Distance from each question to the nearest stored chunk said by then, with no threshold. A question whose nearest chunk is beyond `max-distance` (and no recent speech within it) gets "not covered yet" without a chat call.

| max-distance | Answerable questions kept | Asked before the answer, kept | Off-topic dropped |
| --- | --- | --- | --- |
| 0.60 | 0.97 (29/30) | 0.81 (21/26) | 0.75 (6/8) |
| 0.65 | 0.97 (29/30) | 0.85 (22/26) | 0.63 (5/8) |
| 0.70 | 0.97 (29/30) | 0.88 (23/26) | 0.38 (3/8) |
| 0.75 | 1.00 (30/30) | 0.96 (25/26) | 0.38 (3/8) |
| 0.80 | 1.00 (30/30) | 1.00 (26/26) | 0.38 (3/8) |
| 0.85 | 1.00 (30/30) | 1.00 (26/26) | 0.38 (3/8) |

## Per question

| Id | Question | Asked at | Answer span | Rank | Nearest distance | Status | Cites the span |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | Why does every pair of words get the same distance with one-hot vectors? | 00:08:30 | 00:05:00 to 00:07:30 | 1 | 0.265 | ANSWERED | yes |
| 2 | What is the computational problem of one-hot vectors with a very large vocabulary? | 00:05:30 | 00:03:30 to 00:04:30 | 1 | 0.426 | ANSWERED | yes |
| 3 | Does Keras drop stop words when it standardizes text? | 00:03:30 | 00:01:30 to 00:02:30 | 1 | 0.450 | ANSWERED | yes |
| 4 | How can directions between word vectors, like puppy to dog, carry meaning? | 00:13:00 | 00:09:30 to 00:12:00 | 1 | 0.395 | ANSWERED | yes |
| 5 | Why do standalone embeddings struggle with words that have several meanings, like bank? | 00:15:00 | 00:12:30 to 00:14:00 | 1 | 0.348 | ANSWERED | yes |
| 6 | What linguistic intuition lets us learn word meaning from the surrounding words? | 00:19:00 | 00:15:30 to 00:18:00 | 1 | 0.437 | ANSWERED | yes |
| 7 | How do we build a matrix counting which words show up in the same sentence? | 00:21:30 | 00:18:00 to 00:20:30 | 1 | 0.389 | ANSWERED | yes |
| 8 | Which two classic methods were first used to compute standalone word embeddings? | 00:23:00 | 00:21:00 to 00:22:00 | 2 | 0.406 | ANSWERED | yes |
| 9 | How can we tell whether a given set of embeddings is any good? | 00:24:30 | 00:22:00 to 00:23:30 | 1 | 0.345 | ANSWERED | yes |
| 10 | What are the per-word bias terms for in the GloVe model? | 00:27:30 | 00:25:00 to 00:26:30 | 3 | 0.470 | ANSWERED | yes |
| 11 | Why apply a log to the co-occurrence counts? | 00:29:00 | 00:27:00 to 00:28:00 | 2 | 0.536 | ANSWERED | yes |
| 12 | Which error do we minimize when fitting the embeddings? | 00:30:00 | 00:28:00 to 00:29:00 | 4 | 0.488 | ANSWERED | yes |
| 13 | Why do synonyms get similar vectors even if they rarely appear together? | 00:33:00 | 00:30:30 to 00:32:00 | 2 | 0.382 | ANSWERED | yes |
| 14 | How are the embedding weights learned starting from random values? | 00:38:00 | 00:35:00 to 00:37:00 | 2 | 0.429 | ANSWERED | yes |
| 15 | What is the risk of choosing very long embedding vectors? | 00:41:30 | 00:39:30 to 00:40:30 | 1 | 0.402 | ANSWERED | yes |
| 16 | How were the high-dimensional embeddings projected to 2D for the plot? | 00:44:30 | 00:42:30 to 00:43:30 | 1 | 0.369 | ANSWERED | yes |
| 17 | How does brother minus man plus woman give sister? | 00:46:00 | 00:43:30 to 00:45:00 | 1 | 0.540 | ANSWERED | yes |
| 18 | Can embeddings trained on internet text inherit biases? | 00:48:00 | 00:46:00 to 00:47:00 | 1 | 0.500 | ANSWERED | yes |
| 19 | When should I use pretrained GloVe vectors instead of training my own? | 00:51:00 | 00:49:00 to 00:50:00 | 1 | 0.423 | ANSWERED | yes |
| 20 | Why might pretrained embeddings not work well for medical or legal jargon? | 00:51:30 | 00:50:00 to 00:50:30 | 1 | 0.471 | ANSWERED | yes |
| 21 | What happens to sentences shorter or longer than the maximum length? | 00:53:30 | 00:51:30 to 00:52:30 | 1 | 0.514 | ANSWERED | yes |
| 22 | What does the Keras Embedding layer do with the integer tokens? | 00:55:00 | 00:52:30 to 00:54:00 | 1 | 0.354 | ANSWERED | yes |
| 23 | How does global average pooling turn the table of vectors into one vector? | 00:56:00 | 00:54:30 to 00:55:00 | 1 | 0.339 | ANSWERED | yes |
| 24 | Which indexes are used for the padding and unknown tokens? | 01:01:30 | 00:59:00 to 01:00:30 | 1 | 0.525 | ANSWERED | yes |
| 25 | Why were the GloVe weights frozen during training? | 01:04:30 | 01:02:00 to 01:03:30 | 1 | 0.508 | ANSWERED | yes |
| 26 | What accuracy did the model with frozen GloVe embeddings get? | 01:10:00 | 01:08:00 to 01:09:00 | - | 0.460 | NOT_COVERED | - |
| 27 | Did letting the GloVe embeddings train improve the accuracy? | 01:15:00 | 01:13:30 to 01:14:00 | 1 | 0.401 | ANSWERED | yes |
| 28 | Why not just use the rows of the co-occurrence matrix as word vectors? | 01:14:30 | 01:12:00 to 01:13:30 | - | 0.370 | NOT_COVERED | - |
| 29 | What is double descent? | 00:43:00 | 00:41:00 to 00:42:00 | - | 0.735 | NOT_COVERED | - |
| 30 | How was the maximum song length of 300 chosen? | 00:59:00 | 00:57:30 to 00:58:00 | 1 | 0.454 | ANSWERED | yes |
| 5-early | Why do standalone embeddings struggle with words that have several meanings, like bank? | 00:10:30 | 00:12:30 to 00:14:00 | - | 0.505 | NOT_COVERED | - |
| 6-early | What linguistic intuition lets us learn word meaning from the surrounding words? | 00:13:30 | 00:15:30 to 00:18:00 | - | 0.529 | ANSWERED | - |
| 7-early | How do we build a matrix counting which words show up in the same sentence? | 00:16:00 | 00:18:00 to 00:20:30 | - | 0.556 | NOT_COVERED | - |
| 8-early | Which two classic methods were first used to compute standalone word embeddings? | 00:19:00 | 00:21:00 to 00:22:00 | - | 0.406 | NOT_COVERED | - |
| 9-early | How can we tell whether a given set of embeddings is any good? | 00:20:00 | 00:22:00 to 00:23:30 | - | 0.487 | ANSWERED | - |
| 10-early | What are the per-word bias terms for in the GloVe model? | 00:23:00 | 00:25:00 to 00:26:30 | - | 0.470 | NOT_COVERED | - |
| 11-early | Why apply a log to the co-occurrence counts? | 00:25:00 | 00:27:00 to 00:28:00 | - | 0.589 | NOT_COVERED | - |
| 12-early | Which error do we minimize when fitting the embeddings? | 00:26:00 | 00:28:00 to 00:29:00 | - | 0.488 | NOT_COVERED | - |
| 13-early | Why do synonyms get similar vectors even if they rarely appear together? | 00:28:30 | 00:30:30 to 00:32:00 | - | 0.382 | ANSWERED | - |
| 14-early | How are the embedding weights learned starting from random values? | 00:33:00 | 00:35:00 to 00:37:00 | - | 0.429 | NOT_COVERED | - |
| 15-early | What is the risk of choosing very long embedding vectors? | 00:37:30 | 00:39:30 to 00:40:30 | - | 0.448 | ANSWERED | - |
| 16-early | How were the high-dimensional embeddings projected to 2D for the plot? | 00:40:30 | 00:42:30 to 00:43:30 | - | 0.563 | NOT_COVERED | - |
| 17-early | How does brother minus man plus woman give sister? | 00:41:30 | 00:43:30 to 00:45:00 | - | 0.726 | NOT_COVERED | - |
| 18-early | Can embeddings trained on internet text inherit biases? | 00:44:00 | 00:46:00 to 00:47:00 | - | 0.510 | NOT_COVERED | - |
| 19-early | When should I use pretrained GloVe vectors instead of training my own? | 00:47:00 | 00:49:00 to 00:50:00 | - | 0.516 | NOT_COVERED | - |
| 20-early | Why might pretrained embeddings not work well for medical or legal jargon? | 00:48:00 | 00:50:00 to 00:50:30 | - | 0.549 | NOT_COVERED | - |
| 21-early | What happens to sentences shorter or longer than the maximum length? | 00:49:30 | 00:51:30 to 00:52:30 | - | 0.674 | NOT_COVERED | - |
| 22-early | What does the Keras Embedding layer do with the integer tokens? | 00:50:30 | 00:52:30 to 00:54:00 | - | 0.541 | NOT_COVERED | - |
| 23-early | How does global average pooling turn the table of vectors into one vector? | 00:52:30 | 00:54:30 to 00:55:00 | - | 0.568 | NOT_COVERED | - |
| 24-early | Which indexes are used for the padding and unknown tokens? | 00:57:00 | 00:59:00 to 01:00:30 | - | 0.595 | ANSWERED | - |
| 25-early | Why were the GloVe weights frozen during training? | 01:00:00 | 01:02:00 to 01:03:30 | - | 0.625 | NOT_COVERED | - |
| 26-early | What accuracy did the model with frozen GloVe embeddings get? | 01:06:00 | 01:08:00 to 01:09:00 | - | 0.476 | NOT_COVERED | - |
| 27-early | Did letting the GloVe embeddings train improve the accuracy? | 01:11:30 | 01:13:30 to 01:14:00 | - | 0.449 | NOT_COVERED | - |
| 28-early | Why not just use the rows of the co-occurrence matrix as word vectors? | 01:10:00 | 01:12:00 to 01:13:30 | - | 0.370 | NOT_COVERED | - |
| 29-early | What is double descent? | 00:39:00 | 00:41:00 to 00:42:00 | - | 0.760 | NOT_COVERED | - |
| 30-early | How was the maximum song length of 300 chosen? | 00:55:30 | 00:57:30 to 00:58:00 | - | 0.703 | NOT_COVERED | - |
| 31 | What is the capital of Australia? | 01:17:35 | none | - | 0.909 | NOT_COVERED | - |
| 32 | How do I bake sourdough bread at home? | 01:17:35 | none | - | 0.870 | NOT_COVERED | - |
| 33 | Who won the 2018 football World Cup? | 01:17:35 | none | - | 0.885 | NOT_COVERED | - |
| 34 | How does self-attention compute the weights between tokens in a transformer? | 01:17:35 | none | - | 0.534 | NOT_COVERED | - |
| 35 | How does reinforcement learning use rewards to train an agent? | 01:17:35 | none | - | 0.656 | NOT_COVERED | - |
| 36 | How does bagging work in a random forest? | 01:17:35 | none | - | 0.610 | NOT_COVERED | - |
| 37 | How do LSTMs remember information across long sequences? | 01:17:35 | none | - | 0.533 | NOT_COVERED | - |
| 38 | What is the difference between precision and recall? | 01:17:35 | none | - | 0.658 | NOT_COVERED | - |
