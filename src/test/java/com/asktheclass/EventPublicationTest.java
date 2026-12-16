package com.asktheclass;

import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;

import com.asktheclass.ingestion.Segment;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class EventPublicationTest {

	private static final List<String> SENTENCES = List.of(
			"Word embeddings map each word to a dense vector of numbers.",
			"Similar words end up with similar vectors in that space.",
			"Cosine similarity measures how close two word vectors are.",
			"Training on large text corpora shapes the embedding space.",
			"Each dimension of a vector captures some aspect of meaning.",
			"Word vectors can be added and subtracted like numbers.");

	@Autowired
	LectureService lectures;

	@Autowired
	SegmentIngestionService ingestion;

	@Autowired
	JdbcClient jdbc;

	@Test
	void deletesPublicationsOnceTheirListenersComplete() {
		LectureId id = lectures.create("Events", null).id();
		lectures.start(id, LectureFeed.EXTERNAL);
		for (int i = 0; i < SENTENCES.size(); i++) {
			ingestion.ingest(id, LectureFeed.EXTERNAL, new Segment(i * 10_000L, (i + 1) * 10_000L, SENTENCES.get(i)));
		}
		ingestion.finish(id, LectureFeed.EXTERNAL);

		// ChunkCreated carries the chunk text: once indexed, nothing of it stays in the registry.
		await().atMost(Duration.ofSeconds(30))
			.until(() -> count("SELECT count(*) FROM chunk WHERE lecture_id = :id", id) > 1
					&& count("SELECT count(*) FROM chunk_embedding WHERE lecture_id = :id", id) == count(
							"SELECT count(*) FROM chunk WHERE lecture_id = :id", id)
					&& count("SELECT count(*) FROM event_publication WHERE serialized_event LIKE '%' || CAST(:id AS text) || '%'",
							id) == 0);
	}

	private long count(String sql, LectureId id) {
		return jdbc.sql(sql).param("id", id.value()).query(Long.class).single();
	}

}
