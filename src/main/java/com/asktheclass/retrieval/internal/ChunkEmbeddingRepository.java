package com.asktheclass.retrieval.internal;

import java.util.List;
import java.util.UUID;

import com.asktheclass.ingestion.ChunkCreated;
import com.asktheclass.retrieval.RetrievedChunk;
import com.asktheclass.shared.LectureId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ChunkEmbeddingRepository {

	private final JdbcClient jdbc;

	ChunkEmbeddingRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Stores the embedding of a chunk; does nothing if the chunk is already indexed. */
	public void insert(ChunkCreated chunk, float[] embedding, String model) {
		jdbc.sql("""
				INSERT INTO chunk_embedding (chunk_id, lecture_id, start_ms, end_ms, text, embedding, model)
				VALUES (:chunkId, :lectureId, :startMs, :endMs, :text, CAST(:embedding AS vector), :model)
				ON CONFLICT (chunk_id) DO NOTHING
				""")
			.param("chunkId", chunk.chunkId())
			.param("lectureId", chunk.lectureId().value())
			.param("startMs", chunk.startMs())
			.param("endMs", chunk.endMs())
			.param("text", chunk.text())
			.param("embedding", Vectors.toPgVector(embedding))
			.param("model", model)
			.update();
	}

	public boolean exists(UUID chunkId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM chunk_embedding WHERE chunk_id = :chunkId)")
			.param("chunkId", chunkId)
			.query(Boolean.class)
			.single();
	}

	/** End of the latest indexed chunk of the lecture that ended by {@code upToMs}, or 0. */
	public long indexedUpToMs(LectureId lectureId, long upToMs) {
		return jdbc
			.sql("SELECT COALESCE(MAX(end_ms), 0) FROM chunk_embedding WHERE lecture_id = :lectureId AND end_ms <= :upToMs")
			.param("lectureId", lectureId.value())
			.param("upToMs", upToMs)
			.query(Long.class)
			.single();
	}

	/**
	 * The {@code k} chunks of a lecture nearest to {@code question} among those that ended
	 * by {@code upToMs}. Exact: the distance of every such chunk is computed (ADR 0009).
	 */
	public List<RetrievedChunk> nearest(LectureId lectureId, long upToMs, float[] question, int k) {
		return jdbc.sql("""
				SELECT chunk_id, start_ms, end_ms, text, embedding <=> CAST(:question AS vector) AS distance
				FROM chunk_embedding
				WHERE lecture_id = :lectureId AND end_ms <= :upToMs
				ORDER BY distance, start_ms
				LIMIT :k
				""")
			.param("question", Vectors.toPgVector(question))
			.param("lectureId", lectureId.value())
			.param("upToMs", upToMs)
			.param("k", k)
			.query((rs, row) -> new RetrievedChunk(rs.getObject("chunk_id", UUID.class),
					RetrievedChunk.Source.STORED, rs.getLong("start_ms"), rs.getLong("end_ms"), rs.getString("text"),
					rs.getDouble("distance")))
			.list();
	}

}
