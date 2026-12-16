# Datasets

- `lectures/`: `.vtt` caption files replayed by the simulator.
- `eval/`: evaluation questions with the lecture position each is asked at, the time range of the answer and the expected outcome; read by `RetrievalEvaluationTest`, which writes [`docs/eval-results.md`](../docs/eval-results.md).

## Lectures

| File | Lecture | Length | License |
| --- | --- | --- | --- |
| `sample-lecture.vtt` | Short synthetic lecture written for this project | 3 min | [MIT](../LICENSE), like the code |
| `mit-15773-sp24-lec06-embeddings.vtt` | MIT 15.773 Hands-On Deep Learning, lecture 6: Deep Learning for Natural Language – Embeddings | 1 h 18 min | [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/) |

### Attribution

`mit-15773-sp24-lec06-embeddings.vtt`: Rama Ramakrishnan. *15.773 Hands-On Deep Learning*. Spring 2024. Massachusetts Institute of Technology: MIT OpenCourseWare, https://ocw.mit.edu. License: Creative Commons BY-NC-SA 4.0. Captions downloaded from the [lecture page](https://ocw.mit.edu/courses/15-773-hands-on-deep-learning-spring-2024/resources/15773-sp24-lecture-6-version-2_mp4/) and committed unmodified. This file stays under CC BY-NC-SA 4.0: non-commercial use, with attribution, and adaptations shared under the same license.

Before adding captions of another course, check the license of the video and of the captions, and credit the source here.

## Evaluation questions

`eval/mit-15773-sp24-lec06-embeddings.json` was written for this project by reading the captions of the MIT lecture: each answer range marks where the lecturer answers the question. The questions are under the [MIT License](../LICENSE), like the code.
