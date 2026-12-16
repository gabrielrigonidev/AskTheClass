package com.asktheclass.qa.internal;

import java.net.URI;
import java.util.UUID;

import com.asktheclass.shared.LectureId;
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
class QuestionController {

	private final QuestionService questions;

	QuestionController(QuestionService questions) {
		this.questions = questions;
	}

	/**
	 * Registers a question at the lecture's current position and starts its answer. The
	 * answer is read from the {@code Location} stream.
	 */
	@PostMapping("/lectures/{id}/questions")
	ResponseEntity<QuestionResponse> ask(@PathVariable UUID id,
			@RequestHeader("X-Student-Id") @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9._-]+") String studentId,
			@Valid @RequestBody QuestionRequest request) {
		Question question = questions.ask(LectureId.of(id), studentId, request.text());
		URI stream = URI.create("/questions/" + question.id() + "/stream");
		return ResponseEntity.accepted()
			.location(stream)
			.body(new QuestionResponse(question.id(), question.askedAtMs(), stream.toString()));
	}

	/**
	 * The answer as server-sent events: {@code token} pieces of text, then {@code citations}
	 * and {@code done}.
	 */
	@GetMapping(path = "/questions/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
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
