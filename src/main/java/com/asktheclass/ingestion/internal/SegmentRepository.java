package com.asktheclass.ingestion.internal;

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

}
