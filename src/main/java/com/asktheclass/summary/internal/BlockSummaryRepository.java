package com.asktheclass.summary.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.Timestamps;
import com.asktheclass.summary.BlockSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The {@code block_summary} table.
 */
@Repository
public class BlockSummaryRepository {

	private final JdbcClient jdbc;

	BlockSummaryRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public List<BlockSummary> findByLecture(LectureId lectureId) {
		return jdbc.sql("""
				SELECT block_index, start_ms, end_ms, summary FROM block_summary
				WHERE lecture_id = :lectureId ORDER BY block_index
				""").param("lectureId", lectureId.value()).query(BlockSummaryRepository::map).list();
	}

	Set<Integer> summarizedBlocks(LectureId lectureId) {
		return Set.copyOf(jdbc.sql("SELECT block_index FROM block_summary WHERE lecture_id = :lectureId")
			.param("lectureId", lectureId.value())
			.query(Integer.class)
			.list());
	}

	/** Inserts the summary; returns {@code false} if the block already had one. */
	boolean insert(LectureId lectureId, BlockSummary summary, String model, Integer promptTokens,
			Integer completionTokens) {
		return jdbc.sql("""
				INSERT INTO block_summary
				    (id, lecture_id, block_index, start_ms, end_ms, summary, model, prompt_tokens, completion_tokens)
				VALUES (:id, :lectureId, :blockIndex, :startMs, :endMs, :summary, :model, :promptTokens, :completionTokens)
				ON CONFLICT (lecture_id, block_index) DO NOTHING
				""")
			.param("id", UUID.randomUUID())
			.param("lectureId", lectureId.value())
			.param("blockIndex", summary.blockIndex())
			.param("startMs", summary.startMs())
			.param("endMs", summary.endMs())
			.param("summary", summary.summary())
			.param("model", model)
			.param("promptTokens", promptTokens, java.sql.Types.INTEGER)
			.param("completionTokens", completionTokens, java.sql.Types.INTEGER)
			.update() == 1;
	}

	private static BlockSummary map(ResultSet rs, int row) throws SQLException {
		long startMs = rs.getLong("start_ms");
		return new BlockSummary(rs.getInt("block_index"), startMs, rs.getLong("end_ms"), Timestamps.format(startMs),
				rs.getString("summary"));
	}

}
