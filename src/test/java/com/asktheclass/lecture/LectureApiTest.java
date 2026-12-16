package com.asktheclass.lecture;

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
class LectureApiTest {

	@Autowired
	MockMvcTester mvc;

	@Test
	void createsALectureAndReadsItBack() {
		UUID id = ApiTestSupport.createLecture(mvc, "Attention");

		assertThat(mvc.get().uri("/lectures/{id}", id)).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.title").isEqualTo("Attention");
				assertThat(json).extractingPath("$.status").isEqualTo("CREATED");
				assertThat(json).extractingPath("$.feed").isNull();
				assertThat(json).extractingPath("$.positionMs").isEqualTo(0);
				assertThat(json).extractingPath("$.position").isEqualTo("00:00:00");
			});
	}

	@Test
	void keepsTheTopicAndTheGlossaryWithoutBlanksOrRepeats() {
		String location = mvc.post().uri("/lectures").contentType(MediaType.APPLICATION_JSON).content("""
				{"title": "Embeddings", "topic": "  Word embeddings and how they are trained ",
				 "glossary": [" GloVe", "word2vec", "GloVe", " "]}
				""").exchange().getResponse().getHeader("Location");

		assertThat(mvc.get().uri(location)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.topic").isEqualTo("Word embeddings and how they are trained");
			assertThat(json).extractingPath("$.glossary").asArray().containsExactly("GloVe", "word2vec");
		});
	}

	@Test
	void aLectureWithNoContextHasAnEmptyGlossary() {
		UUID id = ApiTestSupport.createLecture(mvc, "No context");

		assertThat(mvc.get().uri("/lectures/{id}", id)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.topic").isNull();
			assertThat(json).extractingPath("$.glossary").asArray().isEmpty();
		});
	}

	@Test
	void aGlossaryTermTooLongIsRejected() {
		assertThat(mvc.post().uri("/lectures").contentType(MediaType.APPLICATION_JSON).content("""
				{"title": "Long term", "glossary": ["%s"]}
				""".formatted("x".repeat(81)))).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void unknownLectureIsANotFoundProblem() {
		assertThat(mvc.get().uri("/lectures/{id}", UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND)
			.hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.extractingPath("$.detail")
			.asString()
			.contains("does not exist");
	}

	@Test
	void blankTitleIsRejected() {
		assertThat(mvc.post().uri("/lectures").contentType(MediaType.APPLICATION_JSON).content("""
				{"title": "  "}
				""")).hasStatus(HttpStatus.BAD_REQUEST).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
	}

}
