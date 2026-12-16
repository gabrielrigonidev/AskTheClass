package com.asktheclass.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import com.asktheclass.ApiTestSupport;
import com.asktheclass.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@IntegrationTest
class TranscriptApiTest {

	@Autowired
	MockMvcTester mvc;

	private void postSegment(UUID lectureId, long startMs, long endMs, String text) {
		assertThat(mvc.post().uri("/lectures/{id}/segments", lectureId).contentType(MediaType.APPLICATION_JSON).content("""
				{"startMs": %d, "endMs": %d, "text": "%s"}
				""".formatted(startMs, endMs, text))).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void readsWhatWasSaidAndThenOnlyWhatCameAfter() {
		UUID id = ApiTestSupport.createLecture(mvc, "Transcript");
		postSegment(id, 0, 15_000, "Good morning.");
		postSegment(id, 15_000, 30_000, "Today we talk about embeddings.");
		postSegment(id, 62_000, 75_000, "First, one-hot vectors.");

		assertThat(mvc.get().uri("/lectures/{id}/transcript", id)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.segments[*].text").asArray()
				.containsExactly("Good morning.", "Today we talk about embeddings.", "First, one-hot vectors.");
			assertThat(json).extractingPath("$.segments[2].timestamp").isEqualTo("00:01:02");
			assertThat(json).extractingPath("$.more").isEqualTo(false);
		});
		assertThat(mvc.get().uri("/lectures/{id}/transcript?afterMs=30000", id)).hasStatusOk()
			.bodyJson()
			.extractingPath("$.segments[*].text")
			.asArray()
			.containsExactly("First, one-hot vectors.");
	}

	@Test
	void unknownLectureOrNegativeTimeIsRejected() {
		assertThat(mvc.get().uri("/lectures/{id}/transcript", UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
		UUID id = ApiTestSupport.createLecture(mvc, "Bad transcript request");
		assertThat(mvc.get().uri("/lectures/{id}/transcript?afterMs=-1", id)).hasStatus(HttpStatus.BAD_REQUEST);
	}

}
