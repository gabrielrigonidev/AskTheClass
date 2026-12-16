package com.asktheclass.summary.internal;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.summary.BlockSummarized;
import com.asktheclass.summary.BlockSummary;
import com.asktheclass.summary.SummaryService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/**
 * Streams a lecture's summaries to the floating panel: those already stored, then each new
 * one as soon as it is committed.
 */
@Component
class SummaryStream {

	/** One sink per lecture with open streams; removed when its last stream closes. */
	private final Map<LectureId, Sinks.Many<BlockSummary>> live = new ConcurrentHashMap<>();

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
		Flux<BlockSummary> next = live
			.computeIfAbsent(lectureId, id -> Sinks.many().multicast().directBestEffort())
			.asFlux();
		Flux<BlockSummary> stored = Flux.defer(() -> Flux.fromIterable(summaries.list(lectureId)));
		return Flux.merge(next, stored)
			.distinct(BlockSummary::blockIndex)
			.doFinally(signal -> live.computeIfPresent(lectureId,
					(id, sink) -> sink.currentSubscriberCount() == 0 ? null : sink));
	}

	/** Runs after the summary is committed, in the thread that wrote it. */
	@TransactionalEventListener
	void on(BlockSummarized summarized) {
		Sinks.Many<BlockSummary> sink = live.get(summarized.lectureId());
		if (sink != null) {
			sink.tryEmitNext(summarized.summary());
		}
	}

}
