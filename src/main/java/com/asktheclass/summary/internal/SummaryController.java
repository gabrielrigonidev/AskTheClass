package com.asktheclass.summary.internal;

import java.util.List;
import java.util.UUID;

import com.asktheclass.shared.LectureId;
import com.asktheclass.summary.BlockSummary;
import com.asktheclass.summary.SummaryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@Tag(name = "Summaries")
class SummaryController {

	private final SummaryService summaries;

	private final SummaryStream stream;

	SummaryController(SummaryService summaries, SummaryStream stream) {
		this.summaries = summaries;
		this.stream = stream;
	}

	@GetMapping("/lectures/{id}/summaries")
	@Operation(summary = "List the block summaries", description = """
			The summaries written so far, in lecture order. A block is summarized a few seconds after \
			it ends; the last, partial one when the lecture finishes.""")
	List<BlockSummary> list(@PathVariable UUID id) {
		return summaries.list(LectureId.of(id));
	}

	@GetMapping(path = "/lectures/{id}/summaries/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	@Operation(summary = "Stream the block summaries", description = """
			Server-sent `summary` events, with the block index as event id: the summaries written so \
			far, then each new one. The stream stays open, so read it with `EventSource` or `curl -N`; \
			a client that reconnects gets the stored ones again.""")
	@ApiResponse(responseCode = "200", description = "The summary events",
			content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
					schema = @Schema(implementation = BlockSummary.class)))
	Flux<ServerSentEvent<BlockSummary>> stream(@PathVariable UUID id) {
		return stream.stream(LectureId.of(id))
			.map(summary -> ServerSentEvent.<BlockSummary>builder()
				.event("summary")
				.id(String.valueOf(summary.blockIndex()))
				.data(summary)
				.build());
	}

}
