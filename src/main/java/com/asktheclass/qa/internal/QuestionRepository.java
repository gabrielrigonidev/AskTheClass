package com.asktheclass.qa.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.asktheclass.shared.LectureId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The {@code question} table. Every method is one statement, run without an explicit
 * transaction, so no connection is held while the model generates an answer.
 */
@Repository
class QuestionRepository {

	private static final TypeReference<List<Citation>> CITATIONS = new TypeReference<>() {
	};

	private final JdbcClient jdbc;

	private final JsonMapper json;

	QuestionRepository(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	void insert(Question question) {
		jdbc.sql("""
				INSERT INTO question (id, lecture_id, student_id, asked_at_ms, text, status)
				VALUES (:id, :lectureId, :studentId, :askedAtMs, :text, :status)
				""")
			.param("id", question.id())
			.param("lectureId", question.lectureId().value())
			.param("studentId", question.studentId())
			.param("askedAtMs", question.askedAtMs())
			.param("text", question.text())
			.param("status", question.status().name())
			.update();
	}

	Optional<Question> find(UUID id) {
		return jdbc.sql("""
				SELECT id, lecture_id, student_id, asked_at_ms, text, status, answer, citations::text AS citations,
				       prompt_tokens, completion_tokens
				FROM question WHERE id = :id
				""").param("id", id).query(this::map).optional();
	}

	/**
	 * Stores the outcome of a pending question. A question that is no longer pending is left
	 * as it is.
	 *
	 * @param embedding the question embedding, or {@code null} if the search did not run
	 */
	void complete(UUID id, QuestionStatus status, String answer, List<Citation> citations, float[] embedding,
			String model, Integer promptTokens, Integer completionTokens) {
		jdbc.sql("""
				UPDATE question
				SET status = :status, answer = :answer, citations = CAST(:citations AS jsonb),
				    embedding = CAST(:embedding AS vector), model = :model,
				    prompt_tokens = :promptTokens, completion_tokens = :completionTokens, answered_at = now()
				WHERE id = :id AND status = 'PENDING'
				""")
			.param("id", id)
			.param("status", status.name())
			.param("answer", answer)
			.param("citations", json.writeValueAsString(citations))
			.param("embedding", (embedding != null) ? toPgVector(embedding) : null, java.sql.Types.VARCHAR)
			.param("model", model, java.sql.Types.VARCHAR)
			.param("promptTokens", promptTokens, java.sql.Types.INTEGER)
			.param("completionTokens", completionTokens, java.sql.Types.INTEGER)
			.update();
	}

	private Question map(ResultSet rs, int row) throws SQLException {
		return new Question(rs.getObject("id", UUID.class), LectureId.of(rs.getObject("lecture_id", UUID.class)),
				rs.getString("student_id"), rs.getLong("asked_at_ms"), rs.getString("text"),
				QuestionStatus.valueOf(rs.getString("status")), rs.getString("answer"),
				json.readValue(rs.getString("citations"), CITATIONS), rs.getObject("prompt_tokens", Integer.class),
				rs.getObject("completion_tokens", Integer.class));
	}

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
