package com.asktheclass.ingestion.internal;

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
	 * The first {@code limit} segments of a lecture, in the order they were stored.
	 */
	public List<Segment> findFirstByLecture(LectureId lectureId, long limit) {
		return jdbc.sql("""
				SELECT start_ms, end_ms, text FROM transcript_segment
				WHERE lecture_id = :lectureId ORDER BY id LIMIT :limit
				""")
			.param("lectureId", lectureId.value())
			.param("limit", limit)
			.query((rs, row) -> new Segment(rs.getLong("start_ms"), rs.getLong("end_ms"), rs.getString("text")))
			.list();
	}

}
