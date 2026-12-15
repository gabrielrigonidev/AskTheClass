package com.asktheclass.simulator.internal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.util.List;

import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.shared.LectureId;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class LectureReplayerTest {

	private final SegmentIngestionService ingestion = mock(SegmentIngestionService.class);

	private final LectureReplayer replayer = new LectureReplayer(ingestion, due -> {
	}, Clock.systemUTC());

	private final LectureId lectureId = LectureId.random();

	private final List<CaptionCue> cues = List.of(new CaptionCue(0, 1000, "One."), new CaptionCue(1000, 2000, "Two."),
			new CaptionCue(2000, 3000, "Three."));

	@Test
	void finishesTheLectureAfterTheLastCue() throws InterruptedException {
		replayer.replay(lectureId, cues, 1).join();

		InOrder order = inOrder(ingestion);
		order.verify(ingestion, times(3)).ingest(eq(lectureId), eq(LectureFeed.REPLAY), any());
		order.verify(ingestion).finish(lectureId, LectureFeed.REPLAY);
	}

	@Test
	void aFailedReplayFinishesTheLectureWhereItStopped() throws InterruptedException {
		doNothing().doThrow(new IllegalStateException("Database unavailable"))
			.when(ingestion)
			.ingest(eq(lectureId), eq(LectureFeed.REPLAY), any());

		replayer.replay(lectureId, cues, 1).join();

		verify(ingestion, times(2)).ingest(eq(lectureId), eq(LectureFeed.REPLAY), any());
		verify(ingestion).finish(lectureId, LectureFeed.REPLAY);
	}

}
