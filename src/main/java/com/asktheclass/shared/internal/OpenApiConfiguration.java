package com.asktheclass.shared.internal;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.tags.Tag;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ProblemDetail;

/**
 * The OpenAPI description served at {@code /v3/api-docs} and rendered by Swagger UI at
 * {@code /swagger-ui.html}. Operations are documented on the controllers; this class holds
 * what they share: the overview, the tags in workflow order and the error responses.
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {

	private static final String REPOSITORY = "https://github.com/gabrielrigonidev/AskTheClass";

	private static final String DESCRIPTION = """
			Follows a lecture as it happens and answers student questions using only what the \
			lecturer has already said, citing the minute it was said.

			**Try it:** create a lecture, replay a caption file with `POST /lectures/{id}/simulate` \
			(the repository's `datasets/lectures/` has one; `speed` 20 plays an hour in 3 minutes), \
			ask a question with an `X-Student-Id` header, then open the answer stream it returns.

			**Streams:** the answer, the summaries and the suggested questions are server-sent events. \
			Swagger UI shows an answer once its stream closes; the summary and suggestion streams stay \
			open, so read them with `EventSource` or `curl -N` instead. The floating panel at `/panel/` uses all three.

			**Errors** follow Problem Details (RFC 9457).
			""";

	@Bean
	OpenAPI openApi() {
		String version = Objects.requireNonNullElse(getClass().getPackage().getImplementationVersion(), "dev");
		return new OpenAPI()
			.info(new Info().title("AskTheClass API")
				.version(version)
				.description(DESCRIPTION)
				.license(new License().name("MIT").url(REPOSITORY + "/blob/main/LICENSE")))
			.externalDocs(new ExternalDocumentation().description("Architecture and design decisions")
				.url(REPOSITORY + "/blob/main/docs/architecture.md"))
			.tags(List.of(new Tag().name("Lectures").description("Create a lecture and follow its status and clock"),
					new Tag().name("Replay").description("Play a recorded lecture from its captions as if it were live"),
					new Tag().name("Segments")
						.description("Feed a lecture from outside the simulator, such as a transcription client"),
					new Tag().name("Live audio").description("Transcribe the lecture's audio as it plays, in pieces"),
					new Tag().name("Transcript").description("Read what was said so far"),
					new Tag().name("Questions").description("Ask about what was said so far and stream the answer"),
					new Tag().name("Summaries").description("A summary of every 10 minutes of lecture"),
					new Tag().name("Suggestions")
						.description("Questions a student could ask the lecturer about what was just said")));
	}

	/**
	 * Documents the errors as Problem Details: adds {@code 400} (invalid id, parameter or body)
	 * to every operation and {@code 404} (unknown id) to those with an id, and gives every error
	 * response, including those documented on the controllers, the Problem Details body.
	 */
	@Bean
	OpenApiCustomizer problemDetailResponses() {
		return openApi -> {
			if (openApi.getComponents() == null) {
				openApi.setComponents(new Components());
			}
			Map<String, Schema> problemSchemas = ModelConverters.getInstance().read(ProblemDetail.class);
			problemSchemas.forEach(openApi.getComponents()::addSchemas);
			Content problem = new Content().addMediaType("application/problem+json",
					new MediaType().schema(new Schema<>().$ref("#/components/schemas/ProblemDetail")));

			openApi.getPaths().forEach((path, item) -> item.readOperations().forEach(operation -> {
				var responses = operation.getResponses();
				responses.putIfAbsent("400", new ApiResponse().description("Invalid id, parameter or body"));
				if (path.contains("{id}")) {
					responses.putIfAbsent("404", new ApiResponse().description("No lecture, question or suggestion with this id"));
				}
				responses.forEach((status, response) -> {
					if (status.startsWith("4") || status.startsWith("5")) {
						response.setContent(problem);
					}
				});
			}));
		};
	}

}
