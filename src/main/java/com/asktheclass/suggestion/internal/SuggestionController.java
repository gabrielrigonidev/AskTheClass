package com.asktheclass.suggestion.internal;

import java.util.List;
import java.util.UUID;

import com.asktheclass.shared.LectureId;
import com.asktheclass.suggestion.SuggestedQuestion;
import com.asktheclass.suggestion.SuggestionFeedback;
import com.asktheclass.suggestion.SuggestionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@Tag(name = "Suggestions")
class SuggestionController {

	private final SuggestionService suggestions;

	private final SuggestionStream stream;

	SuggestionController(SuggestionService suggestions, SuggestionStream stream) {
		this.suggestions = suggestions;
		this.stream = stream;
	}

	@GetMapping("/lectures/{id}/suggestions")
	@Operation(summary = "List the suggested questions", description = """
			Questions a student could ask the lecturer, suggested so far, oldest first. Every 3 minutes \
			of lecture get up to 2, each citing the span of the transcript that prompted it.""")
	List<SuggestedQuestion> list(@PathVariable UUID id) {
		return suggestions.list(LectureId.of(id));
	}

	@GetMapping(path = "/lectures/{id}/suggestions/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	@Operation(summary = "Stream the suggested questions", description = """
			Server-sent `suggestion` events, with the suggestion id as event id: the questions suggested \
			so far, then each new one. The stream stays open, so read it with `EventSource` or `curl -N`; \
			a client that reconnects gets the stored ones again.""")
	@ApiResponse(responseCode = "200", description = "The suggestion events",
			content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
					schema = @Schema(implementation = SuggestedQuestion.class)))
	Flux<ServerSentEvent<SuggestedQuestion>> stream(@PathVariable UUID id) {
		return stream.stream(LectureId.of(id))
			.map(question -> ServerSentEvent.<SuggestedQuestion>builder()
				.event("suggestion")
				.id(question.id().toString())
				.data(question)
				.build());
	}

	@PutMapping("/suggestions/{id}/feedback")
	@Operation(summary = "Give feedback on a suggested question", description = """
			`USEFUL`, `NOT_USEFUL` or `DISMISSED`, which hides it from the panel. A new verdict replaces \
			the last one.""")
	@ApiResponse(responseCode = "204", description = "Recorded")
	ResponseEntity<Void> feedback(@PathVariable UUID id, @Valid @RequestBody FeedbackRequest request) {
		suggestions.giveFeedback(id, request.feedback());
		return ResponseEntity.noContent().build();
	}

	record FeedbackRequest(@NotNull SuggestionFeedback feedback) {
	}

}
