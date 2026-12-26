package com.asktheclass.ingestion;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import com.asktheclass.ingestion.internal.Chunker;
import com.asktheclass.ingestion.internal.ChunkRepository;
import com.asktheclass.ingestion.internal.ClosedChunk;
import com.asktheclass.ingestion.internal.SegmentRepository;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.TokenCounter;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public API of the ingestion module: receives transcript segments, stores them and
 * closes chunks.
 */
@Service
public class SegmentIngestionService {

	private final LectureService lectures;

	private final SegmentRepository segments;

	private final ChunkRepository chunks;

	private final Chunker chunker;

	private final TokenCounter tokens;

	private final ApplicationEventPublisher events;

	SegmentIngestionService(LectureService lectures, SegmentRepository segments, ChunkRepository chunks,
			Chunker chunker, TokenCounter tokens, ApplicationEventPublisher events) {
		this.tokens = tokens;
		this.lectures = lectures;
		this.segments = segments;
		this.chunks = chunks;
		this.chunker = chunker;
		this.events = events;
	}

	/**
	 * Stores a segment of a live lecture and moves the lecture clock to its end. Segments
	 * must arrive in order of their end time, from the feed the lecture started with.
	 * <p>
	 * Moving the clock first locks the lecture row until commit, which serializes
	 * concurrent segments of the same lecture.
	 */
	@Transactional
	public void ingest(LectureId lectureId, LectureFeed feed, Segment segment) {
		lectures.advanceTo(lectureId, feed, segment.endMs());
		segments.insert(lectureId, segment);
		store(lectureId, chunker.accept(lectureId, segment));
	}

	/**
	 * Ends the transcript of a live lecture: closes the open chunk and finishes the lecture
	 * in one transaction. The lecture row is locked first, so segments still arriving wait
	 * and are then rejected.
	 */
	@Transactional
	public void finish(LectureId lectureId, LectureFeed feed) {
		lectures.lockLive(lectureId, feed);
		store(lectureId, chunker.flush(lectureId));
		lectures.finish(lectureId, feed);
	}

	/**
	 * What was said in a time range: the segments that ended after {@code fromMs} and by
	 * {@code toMs}, joined in order. Empty when no segment ended in the range.
	 */
	/**
	 * The transcript so far, in order: up to {@code limit} segments that ended after
	 * {@code afterMs}. A reader passes the end of the last segment it has to get the next ones.
	 */
	@Transactional(readOnly = true)
	public List<Segment> segmentsAfter(LectureId lectureId, long afterMs, int limit) {
		return segments.findEndingAfter(lectureId, afterMs, limit);
	}

	/** The segments that ended after {@code fromMs} and by {@code toMs}, in order. */
	@Transactional(readOnly = true)
	public List<Segment> segmentsBetween(LectureId lectureId, long fromMs, long toMs) {
		return segments.findEndingBetween(lectureId, fromMs, toMs);
	}

	@Transactional(readOnly = true)
	public Optional<TranscriptExcerpt> textBetween(LectureId lectureId, long fromMs, long toMs) {
		return textBetween(lectureId, fromMs, toMs, Integer.MAX_VALUE);
	}

	/**
	 * What was said in a time range: the segments that ended after {@code fromMs} and by
	 * {@code toMs}, joined in order. When they add up to more than {@code maxTokens}, the
	 * oldest segments are dropped, so the excerpt keeps the newest speech and its start
	 * stays exact; the newest segment is always kept. Empty when no segment ended in the
	 * range.
	 */
	@Transactional(readOnly = true)
	public Optional<TranscriptExcerpt> textBetween(LectureId lectureId, long fromMs, long toMs, int maxTokens) {
		List<Segment> spoken = segments.findEndingBetween(lectureId, fromMs, toMs);
		Deque<Segment> kept = new ArrayDeque<>();
		int total = 0;
		for (Segment segment : spoken.reversed()) {
			int count = tokens.count(segment.text()) + 1;
			if (!kept.isEmpty() && total + count > maxTokens) {
				break;
			}
			kept.addFirst(segment);
			total += count;
		}
		if (kept.isEmpty()) {
			return Optional.empty();
		}
		long startMs = kept.stream().mapToLong(Segment::startMs).min().orElseThrow();
		String text = kept.stream().map(Segment::text).collect(Collectors.joining(" "));
		return Optional.of(new TranscriptExcerpt(startMs, kept.getLast().endMs(), text));
	}

	private void store(LectureId lectureId, List<ClosedChunk> closed) {
		for (ClosedChunk chunk : closed) {
			var stored = chunks.insert(lectureId, chunk);
			events.publishEvent(new ChunkCreated(stored.id(), lectureId, stored.seq(), chunk.startMs(), chunk.endMs(),
					chunk.text()));
		}
	}

}
