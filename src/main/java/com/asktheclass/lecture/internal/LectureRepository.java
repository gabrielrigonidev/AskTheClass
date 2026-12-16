package com.asktheclass.lecture.internal;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.asktheclass.lecture.Lecture;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureStatus;
import com.asktheclass.shared.LectureId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class LectureRepository {

	private static final String COLUMNS = """
			id, title, source_url, status, feed, position_ms, created_at, started_at, finished_at, topic, glossary""";

	private final JdbcClient jdbc;

	LectureRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(Lecture lecture) {
		jdbc.sql("""
				INSERT INTO lecture (id, title, source_url, status, position_ms, created_at, topic, glossary)
				VALUES (:id, :title, :sourceUrl, :status, :positionMs, :createdAt, :topic, :glossary)
				""")
			.param("id", lecture.id().value())
			.param("title", lecture.title())
			.param("sourceUrl", lecture.sourceUrl())
			.param("status", lecture.status().name())
			.param("positionMs", lecture.positionMs())
			.param("createdAt", toOffset(lecture.createdAt()))
			.param("topic", lecture.topic())
			.param("glossary", lecture.glossary().toArray(String[]::new))
			.update();
	}

	public void update(Lecture lecture) {
		jdbc.sql("""
				UPDATE lecture
				SET status = :status, feed = :feed, position_ms = :positionMs, started_at = :startedAt,
				    finished_at = :finishedAt
				WHERE id = :id
				""")
			.param("id", lecture.id().value())
			.param("status", lecture.status().name())
			.param("feed", (lecture.feed() != null) ? lecture.feed().name() : null)
			.param("positionMs", lecture.positionMs())
			.param("startedAt", toOffset(lecture.startedAt()))
			.param("finishedAt", toOffset(lecture.finishedAt()))
			.update();
	}

	public Optional<Lecture> findById(LectureId id) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM lecture WHERE id = :id")
			.param("id", id.value())
			.query(LectureRepository::map)
			.optional();
	}

	public Optional<Lecture> findByIdForUpdate(LectureId id) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM lecture WHERE id = :id FOR UPDATE")
			.param("id", id.value())
			.query(LectureRepository::map)
			.optional();
	}

	private static Lecture map(ResultSet rs, int row) throws SQLException {
		return new Lecture(LectureId.of(rs.getObject("id", UUID.class)), rs.getString("title"),
				rs.getString("source_url"), LectureStatus.valueOf(rs.getString("status")), feed(rs.getString("feed")),
				rs.getLong("position_ms"),
				toInstant(rs.getObject("created_at", OffsetDateTime.class)),
				toInstant(rs.getObject("started_at", OffsetDateTime.class)),
				toInstant(rs.getObject("finished_at", OffsetDateTime.class)), rs.getString("topic"),
				glossary(rs.getArray("glossary")));
	}

	private static List<String> glossary(Array array) throws SQLException {
		return (array != null) ? Arrays.asList((String[]) array.getArray()) : List.of();
	}

	private static LectureFeed feed(String value) {
		return (value != null) ? LectureFeed.valueOf(value) : null;
	}

	private static OffsetDateTime toOffset(Instant instant) {
		return (instant != null) ? instant.atOffset(ZoneOffset.UTC) : null;
	}

	private static Instant toInstant(OffsetDateTime value) {
		return (value != null) ? value.toInstant() : null;
	}

}
