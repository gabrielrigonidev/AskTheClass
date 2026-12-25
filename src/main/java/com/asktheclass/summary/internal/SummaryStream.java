package com.asktheclass.summary.internal;

import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.LiveStreams;
import com.asktheclass.summary.BlockSummarized;
import com.asktheclass.summary.BlockSummary;
import com.asktheclass.summary.SummaryService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import reactor.core.publisher.Flux;

/**
 * Streams a lecture's summaries to the floating panel: those already stored, then each new
 * one as soon as it is committed.
 */
@Component
class SummaryStream {

	private final LiveStreams<BlockSummary> live = new LiveStreams<>();

	private final LectureService lectures;

	private final SummaryService summaries;

	SummaryStream(LectureService lectures, SummaryService summaries) {
		this.lectures = lectures;
		this.summaries = summaries;
	}

	/**
	 * Fails at once if the lecture does not exist. The live feed is subscribed before the
	 * stored summaries are read, so a summary written in between is not missed; one that
	 * arrives both ways is sent once.
	 */
	Flux<BlockSummary> stream(LectureId lectureId) {
		lectures.get(lectureId);
		Flux<BlockSummary> stored = Flux.defer(() -> Flux.fromIterable(summaries.list(lectureId)));
		return Flux.merge(live.next(lectureId), stored).distinct(BlockSummary::blockIndex);
	}

	/** Runs after the summary is committed, in the thread that wrote it. */
	@TransactionalEventListener
	void on(BlockSummarized summarized) {
		live.emit(summarized.lectureId(), summarized.summary());
	}

}
