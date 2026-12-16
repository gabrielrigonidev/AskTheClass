package com.asktheclass.summary.internal;

import java.util.List;
import java.util.UUID;

import com.asktheclass.shared.LectureId;
import com.asktheclass.summary.BlockSummary;
import com.asktheclass.summary.SummaryService;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
class SummaryController {

	private final SummaryService summaries;

	private final SummaryStream stream;

	SummaryController(SummaryService summaries, SummaryStream stream) {
		this.summaries = summaries;
		this.stream = stream;
	}

	/** The block summaries written so far, in lecture order. */
	@GetMapping("/lectures/{id}/summaries")
	List<BlockSummary> list(@PathVariable UUID id) {
		return summaries.list(LectureId.of(id));
	}

	/**
	 * The summaries as server-sent {@code summary} events: those written so far, then each new
	 * one. The stream stays open; a client that reconnects gets the stored ones again.
	 */
	@GetMapping(path = "/lectures/{id}/summaries/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	Flux<ServerSentEvent<BlockSummary>> stream(@PathVariable UUID id) {
		return stream.stream(LectureId.of(id))
			.map(summary -> ServerSentEvent.<BlockSummary>builder()
				.event("summary")
				.id(String.valueOf(summary.blockIndex()))
				.data(summary)
				.build());
	}

}
