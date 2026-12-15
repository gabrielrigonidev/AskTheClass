package com.asktheclass.ingestion.internal;

import java.util.UUID;

import com.asktheclass.shared.LectureId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ChunkRepository {

	public record StoredChunk(UUID id, int seq) {
	}

	private final JdbcClient jdbc;

	ChunkRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Inserts the chunk with the next sequence number of its lecture. Callers serialize
	 * inserts per lecture (see SegmentIngestionService#ingest).
	 */
	public StoredChunk insert(LectureId lectureId, ClosedChunk chunk) {
		UUID id = UUID.randomUUID();
		int seq = jdbc.sql("""
				INSERT INTO chunk (id, lecture_id, seq, start_ms, end_ms, text, token_count)
				VALUES (:id, :lectureId,
				        (SELECT COALESCE(MAX(seq) + 1, 0) FROM chunk WHERE lecture_id = :lectureId),
				        :startMs, :endMs, :text, :tokenCount)
				RETURNING seq
				""")
			.param("id", id)
			.param("lectureId", lectureId.value())
			.param("startMs", chunk.startMs())
			.param("endMs", chunk.endMs())
			.param("text", chunk.text())
			.param("tokenCount", chunk.tokenCount())
			.query(Integer.class)
			.single();
		return new StoredChunk(id, seq);
	}

	public long countByLecture(LectureId lectureId) {
		return jdbc.sql("SELECT count(*) FROM chunk WHERE lecture_id = :lectureId")
			.param("lectureId", lectureId.value())
			.query(Long.class)
			.single();
	}

}
