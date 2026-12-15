package com.asktheclass.ingestion.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import com.asktheclass.IntegrationTest;
import com.asktheclass.ingestion.Segment;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.AskTheClassProperties;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.TokenCounter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The open chunk lives in memory, so after a rollback or a lost buffer the stored chunks
 * must still be exactly those of an undisturbed run over the stored segments: no text
 * lost, none repeated.
 */
@IntegrationTest
class ChunkerRecoveryTest {

	@Autowired
	LectureService lectures;

	@Autowired
	SegmentIngestionService ingestion;

	@Autowired
	PlatformTransactionManager transactionManager;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	TokenCounter tokens;

	@Autowired
	AskTheClassProperties properties;

	record Chunk(long startMs, long endMs, String text) {
	}

	@Test
	void segmentsRolledBackAfterTheChunkerTookThemAreNotChunked() {
		LectureId id = startedLecture("Rolled back segments");
		List<Segment> stored = new ArrayList<>();

		for (int i = 0; i < 40; i++) {
			if (i % 5 == 2) {
				// The chunker takes the segment, then the transaction rolls back; the client retries.
				Segment segment = segment(i);
				rolledBack(() -> ingestion.ingest(id, LectureFeed.EXTERNAL, segment));
			}
			ingest(id, segment(i), stored);
		}
		ingestion.finish(id, LectureFeed.EXTERNAL);

		assertThat(storedChunks(id)).containsExactlyElementsOf(undisturbedRun(stored));
	}

	@Test
	void aLostBufferIsRebuiltFromTheStoredSegments() {
		LectureId id = startedLecture("Lost buffer");
		List<Segment> stored = new ArrayList<>();

		for (int i = 0; i < 40; i++) {
			if (i == 23) {
				// Finishing drops the lecture's buffer, then rolls back: the buffer is gone, as after a restart.
				rolledBack(() -> ingestion.finish(id, LectureFeed.EXTERNAL));
			}
			ingest(id, segment(i), stored);
		}
		ingestion.finish(id, LectureFeed.EXTERNAL);

		assertThat(storedChunks(id)).containsExactlyElementsOf(undisturbedRun(stored));
	}

	private LectureId startedLecture(String title) {
		LectureId id = lectures.create(title, null).id();
		lectures.start(id, LectureFeed.EXTERNAL);
		return id;
	}

	private void ingest(LectureId id, Segment segment, List<Segment> stored) {
		ingestion.ingest(id, LectureFeed.EXTERNAL, segment);
		stored.add(segment);
	}

	private void rolledBack(Runnable action) {
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			action.run();
			status.setRollbackOnly();
		});
	}

	/** Each segment ends mid-sentence, so sentences always span two segments. */
	private static Segment segment(int i) {
		return new Segment(i * 2000L, i * 2000L + 2000,
				"word %d closes this sentence. Then sentence %d opens with".formatted(i, i + 1));
	}

	private List<Chunk> undisturbedRun(List<Segment> segments) {
		AskTheClassProperties.Chunking chunking = properties.chunking();
		ChunkAssembler assembler = new ChunkAssembler(chunking.targetTokens(), chunking.overlapSentences(), tokens,
				new SentenceSplitter());
		List<ClosedChunk> closed = new ArrayList<>();
		segments.forEach(segment -> closed.addAll(assembler.accept(segment)));
		closed.addAll(assembler.flush());
		assertThat(closed).as("chunks of an undisturbed run").hasSizeGreaterThan(3);
		return closed.stream().map(chunk -> new Chunk(chunk.startMs(), chunk.endMs(), chunk.text())).toList();
	}

	private List<Chunk> storedChunks(LectureId id) {
		return jdbc.sql("SELECT start_ms, end_ms, text FROM chunk WHERE lecture_id = :id ORDER BY seq")
			.param("id", id.value())
			.query(Chunk.class)
			.list();
	}

}
