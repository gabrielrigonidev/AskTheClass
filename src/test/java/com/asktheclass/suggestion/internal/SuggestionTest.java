package com.asktheclass.suggestion.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.asktheclass.IntegrationTest;
import com.asktheclass.ScriptedChatModel;
import com.asktheclass.ingestion.ChunkCreated;
import com.asktheclass.ingestion.Segment;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.suggestion.SuggestedQuestion;
import com.asktheclass.suggestion.SuggestionFeedback;
import com.asktheclass.suggestion.SuggestionKind;
import com.asktheclass.suggestion.SuggestionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import reactor.core.publisher.Flux;

/**
 * Every 3-minute window gets one round of suggestions once a chunk ends past it. A question
 * cites a span of its window, never what comes after; invented span ids and repeats of earlier
 * questions are dropped, and an event delivered twice never calls the model again.
 */
@IntegrationTest
class SuggestionTest {

	private static final long MINUTE_MS = 60_000;

	private static final String NONE = """
			{"questions": []}""";

	@Autowired
	LectureService lectures;

	@Autowired
	SegmentIngestionService ingestion;

	@Autowired
	SuggestionService suggestions;

	@Autowired
	SuggestionTrigger trigger;

	@Autowired
	SuggestionStream stream;

	@Autowired
	QuestionSuggester suggester;

	@Autowired
	SuggestionRepository repository;

	@Autowired
	EmbeddingModel embeddingModel;

	@Autowired
	ScriptedChatModel chatModel;

	@Autowired
	MockMvcTester mvc;

	/** Appears in every sentence of this test's lectures, to find their prompts. */
	private final String tag = "tag-" + UUID.randomUUID().toString().substring(0, 8);

	@BeforeEach
	void scriptTheModel() {
		chatModel.reset();
		chatModel.replyWith(prompt -> {
			String text = prompt.getContents();
			if (!text.contains(tag)) {
				return Flux.just(NONE);
			}
			if (text.contains("Transcript from 00:00:00 to 00:03:00")) {
				return Flux.just("""
						{"questions": [
						  {"question": "What exactly is a word vector?", "kind": "clarify", "span": "S1"},
						  {"question": "Which minute was never said?", "kind": "DEEPER", "span": "S9"}
						]}""");
			}
			if (text.contains("Transcript from 00:03:00 to 00:06:00")) {
				return Flux.just("""
						{"questions": [
						  {"question": "What exactly is a word vector?", "kind": "CLARIFY", "span": "S1"},
						  {"question": "Could you show an example with two similar words?", "kind": "EXAMPLE", "span": "[S2]"}
						]}""");
			}
			return Flux.just(NONE);
		});
	}

	@Test
	void suggestsQuestionsForEachWindowOnceTheLectureMovesPastIt() throws Exception {
		LectureId id = lectures.create("Suggestions", "https://www.youtube.com/watch?v=abc", "Word vectors", List.of())
			.id();
		lectures.start(id, LectureFeed.EXTERNAL);
		say(id, 1, 4);

		// The chunk that ends at 03:00 closes when minute 4 arrives: the first window is complete.
		await().atMost(Duration.ofSeconds(30)).until(() -> suggestions.list(id).size() == 1);
		SuggestedQuestion first = suggestions.list(id).getFirst();
		assertThat(first.text()).isEqualTo("What exactly is a word vector?");
		assertThat(first.kind()).isEqualTo(SuggestionKind.CLARIFY);
		assertThat(first.startMs()).isZero();
		assertThat(first.endMs()).isEqualTo(MINUTE_MS);
		assertThat(first.quote()).startsWith("In minute 1,");
		assertThat(first.link()).isEqualTo("https://www.youtube.com/watch?v=abc&t=0s");
		String firstRound = chatModel.lastPromptContaining("Transcript from 00:00:00 to 00:03:00");
		assertThat(firstRound).contains("Lecture topic: Word vectors", "[S3] 00:02:00 In minute 3,")
			.doesNotContain("In minute 4,", "Questions already suggested:");

		// A panel opens the stream: it gets the stored question, then the next one.
		CompletableFuture<List<SuggestedQuestion>> received = stream.stream(id).take(2).collectList().toFuture();
		say(id, 5, 7);

		await().atMost(Duration.ofSeconds(30)).until(() -> suggestions.list(id).size() == 2);
		SuggestedQuestion second = suggestions.list(id).getLast();
		assertThat(second.text()).isEqualTo("Could you show an example with two similar words?");
		assertThat(second.kind()).isEqualTo(SuggestionKind.EXAMPLE);
		assertThat(second.timestamp()).isEqualTo("00:04:00");
		String secondRound = chatModel.lastPromptContaining("Transcript from 00:03:00 to 00:06:00");
		assertThat(secondRound).contains("Questions already suggested:\n- What exactly is a word vector?",
				"In minute 4,", "In minute 6,")
			.doesNotContain("In minute 3,", "In minute 7,");
		assertThat(received.get(30, TimeUnit.SECONDS)).extracting(SuggestedQuestion::id)
			.containsExactly(first.id(), second.id());

		// The same event delivered again: nothing new is written and the model is not called.
		long calls = chatModel.callsContaining(tag, "Transcript from");
		trigger.on(new ChunkCreated(UUID.randomUUID(), id, 99, 0, 6 * MINUTE_MS, "repeated"));
		assertThat(suggestions.list(id)).hasSize(2);
		assertThat(chatModel.callsContaining(tag, "Transcript from")).isEqualTo(calls);
	}

	@Test
	void roundsStoringAtTheSameTimeNeverKeepTheSameQuestion() throws Exception {
		QuestionSuggester.Candidate candidate = new QuestionSuggester.Candidate(SuggestionKind.CONNECT,
				"How does this relate to one-hot vectors?", new Span("S1", 0, MINUTE_MS, "said"));
		float[] vector = embeddingModel.embed(candidate.text());
		for (int attempt = 0; attempt < 10; attempt++) {
			LectureId id = lectures.create("Concurrent rounds", null).id();
			repository.claim(id, new Windows.Window(0, 0, 3 * MINUTE_MS));
			repository.claim(id, new Windows.Window(1, 3 * MINUTE_MS, 6 * MINUTE_MS));
			CyclicBarrier together = new CyclicBarrier(2);
			int stored = 0;
			try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
				List<Future<List<SuggestedQuestion>>> rounds = List.of(0, 1)
					.stream()
					.map(round -> pool.submit(() -> {
						together.await();
						return suggester.store(id, round, null, List.of(candidate), List.of(vector),
								new QuestionSuggester.Call("test", null, null));
					}))
					.toList();
				for (Future<List<SuggestedQuestion>> round : rounds) {
					stored += round.get(30, TimeUnit.SECONDS).size();
				}
			}
			assertThat(stored).isEqualTo(1);
			assertThat(suggestions.list(id)).hasSize(1);
		}
	}

	@Test
	void recordsTheStudentsFeedback() {
		LectureId id = lectures.create("Suggestion feedback", null).id();
		lectures.start(id, LectureFeed.EXTERNAL);
		say(id, 1, 4);
		await().atMost(Duration.ofSeconds(30)).until(() -> suggestions.list(id).size() == 1);
		UUID suggestion = suggestions.list(id).getFirst().id();

		assertThat(feedback(suggestion, "USEFUL")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(suggestions.list(id).getFirst().feedback()).isEqualTo(SuggestionFeedback.USEFUL);
		assertThat(feedback(suggestion, "DISMISSED")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mvc.get().uri("/lectures/{id}/suggestions", id.value())).hasStatusOk()
			.bodyJson()
			.extractingPath("$[0].feedback")
			.isEqualTo("DISMISSED");

		assertThat(feedback(suggestion, "GREAT")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(mvc.put().uri("/suggestions/{id}/feedback", suggestion).contentType(MediaType.APPLICATION_JSON)
			.content("{}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(feedback(UUID.randomUUID(), "USEFUL")).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void listsNothingForALectureThatDoesNotExist() {
		assertThat(mvc.get().uri("/lectures/{id}/suggestions", UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri("/lectures/{id}/suggestions/stream", UUID.randomUUID()))
			.hasStatus(HttpStatus.NOT_FOUND);
	}

	/**
	 * One segment per minute, from minute {@code from} to {@code to}. Each sentence is longer
	 * than half a test chunk, so a chunk closes, at the end of a minute, as the next one arrives.
	 */
	private void say(LectureId id, int from, int to) {
		for (int minute = from; minute <= to; minute++) {
			ingestion.ingest(id, LectureFeed.EXTERNAL, new Segment((minute - 1) * MINUTE_MS, minute * MINUTE_MS,
					"""
							In minute %d, the %s lecture explains how word vectors place similar words close \
							together, so the model can compare their meanings by the angle between their \
							directions.""".formatted(minute, tag)));
		}
	}

	private MvcTestResult feedback(UUID suggestion, String value) {
		return mvc.put()
			.uri("/suggestions/{id}/feedback", suggestion)
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"feedback": "%s"}""".formatted(value))
			.exchange();
	}

}
