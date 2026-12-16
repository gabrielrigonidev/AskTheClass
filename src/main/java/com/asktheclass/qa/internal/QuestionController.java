package com.asktheclass.qa.internal;

import java.net.URI;
import java.util.UUID;

import com.asktheclass.shared.LectureId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@Tag(name = "Questions")
class QuestionController {

	private final QuestionService questions;

	QuestionController(QuestionService questions) {
		this.questions = questions;
	}

	@PostMapping("/lectures/{id}/questions")
	@Operation(summary = "Ask a question", description = """
			Fixes the lecture position now: the answer only uses what was said up to `askedAtMs`, \
			however late its stream is opened. The answer starts at once; read it from `stream`.""")
	@ApiResponse(responseCode = "202", description = "Accepted; `Location` and `stream` point to the answer stream")
	ResponseEntity<QuestionResponse> ask(@PathVariable UUID id,
			@Parameter(description = "Who asks: letters, digits, `.`, `_` or `-`", example = "student-1")
			@RequestHeader("X-Student-Id") @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9._-]+") String studentId,
			@Valid @RequestBody QuestionRequest request) {
		Question question = questions.ask(LectureId.of(id), studentId, request.text());
		URI stream = URI.create("/questions/" + question.id() + "/stream");
		return ResponseEntity.accepted()
			.location(stream)
			.body(new QuestionResponse(question.id(), question.askedAtMs(), stream.toString()));
	}

	@GetMapping(path = "/questions/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	@Operation(summary = "Stream the answer", description = """
			Server-sent events: `token` pieces of the answer as the model writes them, then \
			`citations` (the spans it cites, each with a link to its moment in the video) and `done` \
			(`ANSWERED`, `NOT_COVERED` or `FAILED`, with the token counts). Opening it again, during \
			or after the answer, replays it without calling the model again.""")
	@ApiResponse(responseCode = "200", description = "The answer events",
			content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
					schema = @Schema(oneOf = { AnswerEvent.Token.class, AnswerEvent.Citations.class,
							AnswerEvent.Done.class })))
	Flux<ServerSentEvent<AnswerEvent>> stream(@PathVariable UUID id) {
		return questions.stream(id)
			.map(event -> ServerSentEvent.<AnswerEvent>builder().event(event.name()).data(event).build());
	}

	record QuestionRequest(@NotBlank @Size(max = 1000) String text) {
	}

	/**
	 * @param askedAtMs the lecture position the answer uses
	 */
	record QuestionResponse(UUID questionId, long askedAtMs, String stream) {
	}

}
