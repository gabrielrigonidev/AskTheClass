package com.asktheclass.simulator.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import com.asktheclass.ingestion.Segment;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.shared.LectureId;
import com.asktheclass.simulator.ReplayPacer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Replays the cues of a lecture on a virtual thread, as if the lecture were live.
 * <p>
 * Each cue is delivered at its end time, divided by the speed factor: its text only
 * exists once it has been spoken. Delivery times are computed from the replay start, so
 * processing time does not accumulate as drift. After the last cue the lecture finishes.
 * If a delivery fails, the lecture finishes where the replay stopped: students keep what
 * was said, and the lecture does not stay live with no one feeding it.
 */
@Component
class LectureReplayer {

	private static final Logger log = LoggerFactory.getLogger(LectureReplayer.class);

	private final SegmentIngestionService ingestion;

	private final ReplayPacer pacer;

	private final Clock clock;

	LectureReplayer(SegmentIngestionService ingestion, ReplayPacer pacer, Clock clock) {
		this.ingestion = ingestion;
		this.pacer = pacer;
		this.clock = clock;
	}

	/**
	 * Starts the replay of a lecture that is already live and returns its thread.
	 */
	Thread replay(LectureId lectureId, List<CaptionCue> cues, double speed) {
		List<CaptionCue> ordered = cues.stream().sorted(Comparator.comparingLong(CaptionCue::endMs)).toList();
		return Thread.ofVirtual()
			.name("replay-" + lectureId)
			.start(() -> run(lectureId, ordered, speed));
	}

	private void run(LectureId lectureId, List<CaptionCue> cues, double speed) {
		Instant startedAt = clock.instant();
		log.info("Replaying lecture {}: {} cues at {}x", lectureId, cues.size(), speed);
		try {
			for (CaptionCue cue : cues) {
				pacer.awaitUntil(startedAt.plusNanos((long) (cue.endMs() * 1_000_000d / speed)));
				ingestion.ingest(lectureId, LectureFeed.REPLAY, new Segment(cue.startMs(), cue.endMs(), cue.text()));
			}
		}
		catch (InterruptedException ex) {
			// Only an explicit interrupt gets here; the lecture is left LIVE, as after a restart.
			Thread.currentThread().interrupt();
			log.warn("Replay of lecture {} interrupted; the lecture stays LIVE", lectureId);
			return;
		}
		catch (RuntimeException ex) {
			log.error("Replay of lecture {} failed; finishing the lecture where it stopped", lectureId, ex);
		}
		try {
			ingestion.finish(lectureId, LectureFeed.REPLAY);
			log.info("Lecture {} finished", lectureId);
		}
		catch (RuntimeException ex) {
			log.error("Could not finish lecture {}; it stays LIVE", lectureId, ex);
		}
	}

}
