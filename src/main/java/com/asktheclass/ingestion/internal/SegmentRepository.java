package com.asktheclass.ingestion.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import com.asktheclass.ingestion.Segment;
import com.asktheclass.shared.LectureId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SegmentRepository {

	private final JdbcClient jdbc;

	SegmentRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(LectureId lectureId, Segment segment) {
		jdbc.sql("""
				INSERT INTO transcript_segment (lecture_id, start_ms, end_ms, text)
				VALUES (:lectureId, :startMs, :endMs, :text)
				""")
			.param("lectureId", lectureId.value())
			.param("startMs", segment.startMs())
			.param("endMs", segment.endMs())
			.param("text", segment.text())
			.update();
	}

	public long countByLecture(LectureId lectureId) {
		return jdbc.sql("SELECT count(*) FROM transcript_segment WHERE lecture_id = :lectureId")
			.param("lectureId", lectureId.value())
			.query(Long.class)
			.single();
	}

	/**
	 * Segments of a lecture that ended after {@code fromMs} and by {@code toMs}, in the order
	 * they were stored.
	 */
	public List<Segment> findEndingBetween(LectureId lectureId, long fromMs, long toMs) {
		return jdbc.sql("""
				SELECT start_ms, end_ms, text FROM transcript_segment
				WHERE lecture_id = :lectureId AND end_ms > :fromMs AND end_ms <= :toMs ORDER BY id
				""")
			.param("lectureId", lectureId.value())
			.param("fromMs", fromMs)
			.param("toMs", toMs)
			.query(SegmentRepository::map)
			.list();
	}

	/**
	 * Up to {@code limit} segments of a lecture that ended after {@code afterMs}, in the order
	 * they were stored.
	 */
	public List<Segment> findEndingAfter(LectureId lectureId, long afterMs, int limit) {
		return jdbc.sql("""
				SELECT start_ms, end_ms, text FROM transcript_segment
				WHERE lecture_id = :lectureId AND end_ms > :afterMs ORDER BY id LIMIT :limit
				""")
			.param("lectureId", lectureId.value())
			.param("afterMs", afterMs)
			.param("limit", limit)
			.query(SegmentRepository::map)
			.list();
	}

	/**
	 * The first {@code limit} segments of a lecture, in the order they were stored.
	 */
	public List<Segment> findFirstByLecture(LectureId lectureId, long limit) {
		return jdbc.sql("""
				SELECT start_ms, end_ms, text FROM transcript_segment
				WHERE lecture_id = :lectureId ORDER BY id LIMIT :limit
				""")
			.param("lectureId", lectureId.value())
			.param("limit", limit)
			.query(SegmentRepository::map)
			.list();
	}

	private static Segment map(ResultSet rs, int row) throws SQLException {
		return new Segment(rs.getLong("start_ms"), rs.getLong("end_ms"), rs.getString("text"));
	}

}
