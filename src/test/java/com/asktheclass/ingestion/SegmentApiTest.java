package com.asktheclass.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import com.asktheclass.ApiTestSupport;
import com.asktheclass.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@IntegrationTest
class SegmentApiTest {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	private MvcTestResult postSegment(UUID lectureId, long startMs, long endMs, String text) {
		return mvc.post().uri("/lectures/{id}/segments", lectureId).contentType(MediaType.APPLICATION_JSON).content("""
				{"startMs": %d, "endMs": %d, "text": "%s"}
				""".formatted(startMs, endMs, text)).exchange();
	}

	@Test
	void firstSegmentStartsTheLectureAndMovesItsClock() {
		UUID id = ApiTestSupport.createLecture(mvc, "External segments");

		assertThat(postSegment(id, 0, 4000, "Good morning.")).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(mvc.get().uri("/lectures/{id}", id)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.status").isEqualTo("LIVE");
			assertThat(json).extractingPath("$.feed").isEqualTo("EXTERNAL");
			assertThat(json).extractingPath("$.positionMs").isEqualTo(4000);
		});
	}

	@Test
	void segmentBehindTheLectureClockIsAConflict() {
		UUID id = ApiTestSupport.createLecture(mvc, "Out of order");
		postSegment(id, 0, 4000, "First.");

		assertThat(postSegment(id, 1000, 2000, "Late.")).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.extractingPath("$.detail")
			.asString()
			.contains("behind the lecture clock");
	}

	@Test
	void segmentEndingBeforeItStartsIsRejected() {
		UUID id = ApiTestSupport.createLecture(mvc, "Invalid segment");

		assertThat(postSegment(id, 5000, 4000, "Backwards.")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void finishClosesTheOpenChunkAndEndsTheLecture() {
		UUID id = ApiTestSupport.createLecture(mvc, "Finished by its client");
		postSegment(id, 0, 4000, "Good morning. Today we talk");
		postSegment(id, 4000, 8000, "about attention.");

		assertThat(mvc.post().uri("/lectures/{id}/finish", id)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(mvc.get().uri("/lectures/{id}", id)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.status").isEqualTo("FINISHED");
			assertThat(json).extractingPath("$.positionMs").isEqualTo(8000);
		});
		assertThat(jdbc.sql("SELECT text FROM chunk WHERE lecture_id = :id").param("id", id).query(String.class).list())
			.containsExactly("Good morning. Today we talk about attention.");
		assertThat(postSegment(id, 8000, 9000, "Too late.")).hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void finishingALectureThatHasNotStartedIsAConflict() {
		UUID id = ApiTestSupport.createLecture(mvc, "Never started");

		assertThat(mvc.post().uri("/lectures/{id}/finish", id)).hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void segmentForAnUnknownLectureIsNotFound() {
		assertThat(postSegment(UUID.randomUUID(), 0, 1000, "Nobody here.")).hasStatus(HttpStatus.NOT_FOUND);
	}

}
