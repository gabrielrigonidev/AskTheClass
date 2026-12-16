package com.asktheclass.retrieval.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import com.asktheclass.IntegrationTest;
import com.asktheclass.WordHashingEmbeddingModel;
import com.asktheclass.ingestion.ChunkCreated;
import com.asktheclass.shared.LectureId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class ChunkIndexerTest {

	@Autowired
	ChunkIndexer indexer;

	@Autowired
	JdbcClient jdbc;

	@Test
	void indexesAChunkOnceWhenItsEventArrivesTwice() {
		ChunkCreated chunk = new ChunkCreated(UUID.randomUUID(), LectureId.random(), 0, 1_000, 6_000,
				"Embeddings map words to vectors.");

		// The listener is asynchronous: both deliveries may run at the same time.
		indexer.on(chunk);
		indexer.on(chunk);

		await().atMost(Duration.ofSeconds(10)).until(() -> rows(chunk) == 1);
		Map<String, Object> row = jdbc.sql("""
				SELECT lecture_id, start_ms, end_ms, text, model, vector_dims(embedding) AS dimensions
				FROM chunk_embedding WHERE chunk_id = :id
				""").param("id", chunk.chunkId()).query().singleRow();
		assertThat(row).containsEntry("lecture_id", chunk.lectureId().value())
			.containsEntry("start_ms", 1_000L)
			.containsEntry("end_ms", 6_000L)
			.containsEntry("text", chunk.text())
			.containsEntry("model", WordHashingEmbeddingModel.MODEL)
			.containsEntry("dimensions", 512);
		assertThat(rows(chunk)).isEqualTo(1);
	}

	private long rows(ChunkCreated chunk) {
		return jdbc.sql("SELECT count(*) FROM chunk_embedding WHERE chunk_id = :id")
			.param("id", chunk.chunkId())
			.query(Long.class)
			.single();
	}

}
