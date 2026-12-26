package com.asktheclass.suggestion.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.UUID;

import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.Timestamps;
import com.asktheclass.shared.VideoLinks;
import com.asktheclass.suggestion.SuggestedQuestion;
import com.asktheclass.suggestion.SuggestionFeedback;
import com.asktheclass.suggestion.SuggestionKind;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The {@code suggestion_round} and {@code suggested_question} tables.
 */
@Repository
public class SuggestionRepository {

	private final JdbcClient jdbc;

	SuggestionRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** The suggestions of a lecture, oldest first, with links into its video. */
	public List<SuggestedQuestion> findByLecture(LectureId lectureId, String sourceUrl) {
		return jdbc.sql("""
				SELECT id, kind, text, start_ms, end_ms, quote, feedback FROM suggested_question
				WHERE lecture_id = :lectureId ORDER BY created_at, start_ms
				""")
			.param("lectureId", lectureId.value())
			.query((rs, row) -> map(rs, sourceUrl))
			.list();
	}

	/** Returns {@code false} if no suggestion has this id. */
	public boolean setFeedback(UUID id, SuggestionFeedback feedback) {
		return jdbc.sql("UPDATE suggested_question SET feedback = :feedback WHERE id = :id")
			.param("feedback", feedback.name())
			.param("id", id)
			.update() == 1;
	}

	/** The index after the last window claimed for the lecture; 0 before the first one. */
	int nextRound(LectureId lectureId) {
		return jdbc.sql("SELECT coalesce(max(round_index) + 1, 0) FROM suggestion_round WHERE lecture_id = :lectureId")
			.param("lectureId", lectureId.value())
			.query(Integer.class)
			.single();
	}

	/** Claims a window for one round; returns {@code false} if it was already claimed. */
	boolean claim(LectureId lectureId, Windows.Window window) {
		return jdbc.sql("""
				INSERT INTO suggestion_round (lecture_id, round_index, start_ms, end_ms)
				VALUES (:lectureId, :roundIndex, :startMs, :endMs)
				ON CONFLICT (lecture_id, round_index) DO NOTHING
				""")
			.param("lectureId", lectureId.value())
			.param("roundIndex", window.index())
			.param("startMs", window.startMs())
			.param("endMs", window.endMs())
			.update() == 1;
	}

	/**
	 * Takes the lecture's lock for the storing of suggestions, held until the transaction ends;
	 * a Postgres advisory lock, so it also holds across instances of the application.
	 */
	void lockLecture(LectureId lectureId) {
		jdbc.sql("SELECT 1 FROM pg_advisory_xact_lock(hashtext('suggested_question'), hashtext(:lectureId))")
			.param("lectureId", lectureId.value().toString())
			.query(Integer.class)
			.single();
	}

	void recordCall(LectureId lectureId, int roundIndex, String model, Integer promptTokens,
			Integer completionTokens) {
		jdbc.sql("""
				UPDATE suggestion_round
				SET model = :model, prompt_tokens = :promptTokens, completion_tokens = :completionTokens
				WHERE lecture_id = :lectureId AND round_index = :roundIndex
				""")
			.param("model", model)
			.param("promptTokens", promptTokens, Types.INTEGER)
			.param("completionTokens", completionTokens, Types.INTEGER)
			.param("lectureId", lectureId.value())
			.param("roundIndex", roundIndex)
			.update();
	}

	/** The texts of the lecture's latest suggestions, newest first. */
	List<String> latestTexts(LectureId lectureId, int limit) {
		return jdbc.sql("""
				SELECT text FROM suggested_question WHERE lecture_id = :lectureId
				ORDER BY created_at DESC, start_ms DESC LIMIT :limit
				""")
			.param("lectureId", lectureId.value())
			.param("limit", limit)
			.query(String.class)
			.list();
	}

	/**
	 * Cosine distance from the embedding to the closest suggestion of the lecture, including
	 * those inserted earlier in the current transaction; 2 when the lecture has none.
	 */
	double nearestDistance(LectureId lectureId, float[] embedding) {
		return jdbc.sql("""
				SELECT coalesce(min(embedding <=> CAST(:embedding AS vector)), 2) FROM suggested_question
				WHERE lecture_id = :lectureId
				""")
			.param("embedding", toPgVector(embedding))
			.param("lectureId", lectureId.value())
			.query(Double.class)
			.single();
	}

	void insert(LectureId lectureId, int roundIndex, SuggestedQuestion question, float[] embedding) {
		jdbc.sql("""
				INSERT INTO suggested_question
				    (id, lecture_id, round_index, kind, text, start_ms, end_ms, quote, embedding)
				VALUES (:id, :lectureId, :roundIndex, :kind, :text, :startMs, :endMs, :quote,
				        CAST(:embedding AS vector))
				""")
			.param("id", question.id())
			.param("lectureId", lectureId.value())
			.param("roundIndex", roundIndex)
			.param("kind", question.kind().name())
			.param("text", question.text())
			.param("startMs", question.startMs())
			.param("endMs", question.endMs())
			.param("quote", question.quote())
			.param("embedding", toPgVector(embedding))
			.update();
	}

	private static SuggestedQuestion map(ResultSet rs, String sourceUrl) throws SQLException {
		long startMs = rs.getLong("start_ms");
		String feedback = rs.getString("feedback");
		return new SuggestedQuestion(rs.getObject("id", UUID.class), SuggestionKind.valueOf(rs.getString("kind")),
				rs.getString("text"), startMs, rs.getLong("end_ms"), Timestamps.format(startMs), rs.getString("quote"),
				VideoLinks.at(sourceUrl, startMs), (feedback != null) ? SuggestionFeedback.valueOf(feedback) : null);
	}

	/** The pgvector text form, {@code [0.1,0.2,...]}, to bind with {@code CAST(:x AS vector)}. */
	private static String toPgVector(float[] vector) {
		StringBuilder text = new StringBuilder(vector.length * 12).append('[');
		for (int i = 0; i < vector.length; i++) {
			if (i > 0) {
				text.append(',');
			}
			text.append(vector[i]);
		}
		return text.append(']').toString();
	}

}
