package com.asktheclass.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.asktheclass.IntegrationTest;
import com.asktheclass.ingestion.Segment;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.ingestion.TranscriptExcerpt;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Milestone 3 acceptance: a search never returns a span the lecturer has not said yet, and
 * it finds what was said seconds ago, before it is a chunk.
 */
@IntegrationTest
class ChunkSearchTest {

	/** Said first, from 00:00 to 01:00: longer than one chunk, so a chunk closes before attention. */
	private static final List<String> EMBEDDINGS = List.of(
			"Word embeddings map each word to a dense vector of numbers.",
			"Similar words end up with similar vectors in that space.",
			"Cosine similarity measures how close two word vectors are.",
			"Training on large text corpora shapes the embedding space.",
			"Each dimension of a vector captures some aspect of meaning.",
			"Word vectors can be added and subtracted like numbers.");

	/** Said next, from 01:00 to 01:40. */
	private static final List<String> ATTENTION = List.of(
			"Attention lets the model weigh every token in the sentence.",
			"Each token builds a query, a key and a value.",
			"The softmax of query and key scores gives the attention weights.",
			"Multiple attention heads learn different relations between tokens.");

	/** Said last, from 01:40 to 01:50: still in the open chunk. */
	private static final String POSITIONAL = "Positional encoding adds order information to every token.";

	private static final long SENTENCE_MS = 10_000;

	private static final long ATTENTION_STARTS_MS = EMBEDDINGS.size() * SENTENCE_MS;

	private static final long LECTURE_POSITION_MS = (EMBEDDINGS.size() + ATTENTION.size() + 1) * SENTENCE_MS;

	@Autowired
	LectureService lectures;

	@Autowired
	SegmentIngestionService ingestion;

	@Autowired
	ChunkSearch search;

	@Autowired
	JdbcClient jdbc;

	@Test
	void neverReturnsWhatTheLecturerHasNotSaidYet() {
		LectureId id = indexedLecture();
		// Relevant to both parts: word vectors were said before the cut, attention after it.
		String question = "How does attention weigh word vectors?";

		SearchResult before = search.search(new SearchRequest(id, question, ATTENTION_STARTS_MS, 5, null));
		SearchResult after = search.search(new SearchRequest(id, question, LECTURE_POSITION_MS, 5, null));

		// Asked before the lecturer got to attention: only what was said by then comes back.
		assertThat(before.chunks()).isNotEmpty().allSatisfy(chunk -> {
			assertThat(chunk.endMs()).isLessThanOrEqualTo(ATTENTION_STARTS_MS);
			assertThat(chunk.text()).doesNotContainIgnoringCase("attention");
		});
		// Asked once it was said, the same question finds it.
		assertThat(after.chunks()).anySatisfy(chunk -> assertThat(chunk.text()).containsIgnoringCase("attention"));
		assertThat(after.chunks()).isSortedAccordingTo((a, b) -> Double.compare(a.distance(), b.distance()));
		assertThat(after.questionEmbedding()).hasSize(512);
	}

	@Test
	void findsRecentSpeechBeforeItBecomesAChunk() {
		LectureId id = indexedLecture();
		String question = "What does positional encoding add?";
		RecentSpeech recent = recentSpeech(id);

		SearchResult withoutRecent = search.search(new SearchRequest(id, question, LECTURE_POSITION_MS, 5, null));
		SearchResult withRecent = search.search(new SearchRequest(id, question, LECTURE_POSITION_MS, 5, recent));

		assertThat(withoutRecent.chunks()).noneSatisfy(chunk -> assertThat(chunk.text()).contains("Positional"));
		assertThat(withRecent.chunks().getFirst()).satisfies(chunk -> {
			assertThat(chunk.source()).isEqualTo(RetrievedChunk.Source.RECENT);
			assertThat(chunk.chunkId()).isNull();
			assertThat(chunk.text()).contains(POSITIONAL);
			assertThat(chunk.endMs()).isEqualTo(LECTURE_POSITION_MS);
		});
	}

	@Test
	void dropsCandidatesThatAreTooFarFromTheQuestion() {
		LectureId id = indexedLecture();

		SearchResult result = search
			.search(new SearchRequest(id, "Which river crosses Paris?", LECTURE_POSITION_MS, 5, recentSpeech(id)));

		assertThat(result.chunks()).isEmpty();
	}

	/**
	 * A lecture fed one sentence per ten-second segment, with every closed chunk indexed.
	 * The last sentence stays in the open chunk.
	 */
	private LectureId indexedLecture() {
		LectureId id = lectures.create("Search", null).id();
		lectures.start(id, LectureFeed.EXTERNAL);
		List<String> sentences = new ArrayList<>(EMBEDDINGS);
		sentences.addAll(ATTENTION);
		sentences.add(POSITIONAL);
		for (int i = 0; i < sentences.size(); i++) {
			Segment segment = new Segment(i * SENTENCE_MS, (i + 1) * SENTENCE_MS, sentences.get(i));
			ingestion.ingest(id, LectureFeed.EXTERNAL, segment);
		}
		await().atMost(Duration.ofSeconds(30))
			.until(() -> count("chunk", id) > 0 && count("chunk_embedding", id) == count("chunk", id));
		return id;
	}

	/** What was said after the last indexed chunk, as the qa module will build it. */
	private RecentSpeech recentSpeech(LectureId id) {
		long indexedUpToMs = search.indexedUpToMs(id, LECTURE_POSITION_MS);
		TranscriptExcerpt excerpt = ingestion.textBetween(id, indexedUpToMs, LECTURE_POSITION_MS, 600)
			.orElseThrow();
		return new RecentSpeech(excerpt.startMs(), excerpt.endMs(), excerpt.text());
	}

	private long count(String table, LectureId id) {
		return jdbc.sql("SELECT count(*) FROM " + table + " WHERE lecture_id = :id")
			.param("id", id.value())
			.query(Long.class)
			.single();
	}

}
