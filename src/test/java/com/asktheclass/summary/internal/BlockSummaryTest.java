package com.asktheclass.summary.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import com.asktheclass.IntegrationTest;
import com.asktheclass.ScriptedChatModel;
import com.asktheclass.ingestion.ChunkCreated;
import com.asktheclass.ingestion.Segment;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureFinished;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.summary.BlockSummary;
import com.asktheclass.summary.SummaryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Each 10-minute block gets one summary as soon as the lecture moves past it, the last partial
 * block gets one when the lecture finishes, and an event delivered twice never summarizes a
 * block twice.
 */
@IntegrationTest
class BlockSummaryTest {

	private static final long MINUTE_MS = 60_000;

	private static final int MINUTES = 25;

	@Autowired
	LectureService lectures;

	@Autowired
	SegmentIngestionService ingestion;

	@Autowired
	SummaryService summaries;

	@Autowired
	BlockSummaryTrigger trigger;

	@Autowired
	SummaryStream stream;

	@Autowired
	ScriptedChatModel chatModel;

	@Autowired
	MockMvcTester mvc;

	/** Appears in every sentence of this test's lecture, to find its prompts. */
	private final String topic = "topic-" + UUID.randomUUID().toString().substring(0, 8);

	@BeforeEach
	void resetModel() {
		chatModel.reset();
		chatModel.replyWith("- The lecturer explained ", "one idea.");
	}

	@Test
	void summarizesEachBlockOnceTheLectureMovesPastIt() {
		LectureId id = lectures.create("Summaries", null, "Vectors that represent words", List.of()).id();
		lectures.start(id, LectureFeed.EXTERNAL);
		for (int minute = 1; minute <= MINUTES; minute++) {
			ingestion.ingest(id, LectureFeed.EXTERNAL, new Segment((minute - 1) * MINUTE_MS, minute * MINUTE_MS,
					"In minute %d, the %s lecture explains one more idea about vectors.".formatted(minute, topic)));
		}

		// Live at 25:00: the blocks 00:00-10:00 and 10:00-20:00 are complete.
		await().atMost(Duration.ofSeconds(30)).until(() -> summaries.list(id).size() == 2);
		String secondBlock = chatModel.lastPromptContaining("from 00:10:00 to 00:20:00");
		assertThat(secondBlock).contains("In minute 11,", "In minute 20,")
			.contains("Lecture topic: Vectors that represent words")
			.doesNotContain("In minute 10,", "In minute 21,");

		ingestion.finish(id, LectureFeed.EXTERNAL);

		await().atMost(Duration.ofSeconds(30)).until(() -> summaries.list(id).size() == 3);
		List<BlockSummary> written = summaries.list(id);
		assertThat(written).extracting(BlockSummary::blockIndex).containsExactly(0, 1, 2);
		assertThat(written.getLast()).isEqualTo(new BlockSummary(2, 20 * MINUTE_MS, MINUTES * MINUTE_MS, "00:20:00",
				"- The lecturer explained one idea."));
		assertThat(chatModel.callsContaining(topic, "Lecture block from")).isEqualTo(3);

		// The same events delivered again: nothing new is written and the model is not called.
		trigger.on(new ChunkCreated(UUID.randomUUID(), id, 99, 0, MINUTES * MINUTE_MS, "repeated"));
		trigger.on(new LectureFinished(id, MINUTES * MINUTE_MS));
		assertThat(summaries.list(id)).hasSize(3);
		assertThat(chatModel.callsContaining(topic, "Lecture block from")).isEqualTo(3);

		assertThat(mvc.get().uri("/lectures/{id}/summaries", id.value())).hasStatusOk()
			.bodyJson()
			.extractingPath("$[1].timestamp")
			.isEqualTo("00:10:00");
	}

	@Test
	void streamsTheStoredSummariesThenEachNewOne() throws Exception {
		LectureId id = lectures.create("Summary stream", null).id();
		lectures.start(id, LectureFeed.EXTERNAL);
		for (int minute = 1; minute <= MINUTES; minute++) {
			ingestion.ingest(id, LectureFeed.EXTERNAL, new Segment((minute - 1) * MINUTE_MS, minute * MINUTE_MS,
					"In minute %d, the %s lecture explains one more idea about vectors.".formatted(minute, topic)));
		}
		await().atMost(Duration.ofSeconds(30)).until(() -> summaries.list(id).size() == 2);
		assertThat(chatModel.lastPromptContaining(topic)).doesNotContain("Lecture topic:");

		// A panel opens the stream: it gets the two stored summaries, then waits.
		CompletableFuture<List<BlockSummary>> received = stream.stream(id).take(3).collectList().toFuture();
		ingestion.finish(id, LectureFeed.EXTERNAL);

		assertThat(received.get(30, TimeUnit.SECONDS)).extracting(BlockSummary::blockIndex)
			.containsExactlyInAnyOrder(0, 1, 2);
	}

	@Test
	void listsNothingForALectureThatDoesNotExist() {
		assertThat(mvc.get().uri("/lectures/{id}/summaries", UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri("/lectures/{id}/summaries/stream", UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
	}

}
