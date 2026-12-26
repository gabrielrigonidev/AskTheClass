package com.asktheclass.shared.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.asktheclass.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@IntegrationTest
class OpenApiTest {

	@Autowired
	MockMvcTester mvc;

	@Test
	void describesEveryEndpointOfTheApi() {
		var docs = assertThat(mvc.get().uri("/v3/api-docs")).hasStatusOk().bodyJson();

		docs.extractingPath("$.info.title").isEqualTo("AskTheClass API");
		docs.extractingPath("$.paths").asMap()
			.containsOnlyKeys("/lectures", "/lectures/{id}", "/lectures/{id}/simulate", "/lectures/{id}/segments",
					"/lectures/{id}/finish", "/lectures/{id}/questions", "/questions/{id}/stream",
					"/lectures/{id}/summaries", "/lectures/{id}/summaries/stream", "/lectures/{id}/audio",
					"/lectures/{id}/transcript", "/lectures/{id}/suggestions",
					"/lectures/{id}/suggestions/stream", "/suggestions/{id}/feedback");
		docs.extractingPath("$.tags[*].name")
			.asArray()
			.containsExactly("Lectures", "Replay", "Segments", "Live audio", "Transcript", "Questions",
					"Summaries", "Suggestions");
	}

	@Test
	void documentsStatusesErrorsAndStreams() {
		var docs = assertThat(mvc.get().uri("/v3/api-docs")).hasStatusOk().bodyJson();

		docs.extractingPath("$.paths['/lectures'].post.responses").asMap().containsKeys("201", "400");
		docs.extractingPath("$.paths['/lectures/{id}/questions'].post.responses").asMap().containsKeys("202", "400", "404");
		docs.extractingPath("$.paths['/lectures/{id}/simulate'].post.responses['409'].content").asMap()
			.containsOnlyKeys("application/problem+json");
		docs.extractingPath("$.paths['/questions/{id}/stream'].get.responses['200'].content").asMap()
			.containsOnlyKeys("text/event-stream");
		for (String status : new String[] { "400", "404", "409", "502", "503" }) {
			docs.extractingPath("$.paths['/lectures/{id}/audio'].post.responses['" + status + "'].content")
				.asMap()
				.containsOnlyKeys("application/problem+json");
		}
		docs.extractingPath("$.components.schemas").asMap().containsKeys("ProblemDetail", "Token", "Citations", "Done");
	}

	@Test
	void servesSwaggerUi() {
		assertThat(mvc.get().uri("/swagger-ui.html")).hasStatus(HttpStatus.FOUND)
			.redirectedUrl()
			.contains("/swagger-ui/index.html");
		assertThat(mvc.get().uri("/swagger-ui/index.html")).hasStatusOk();
	}

}
