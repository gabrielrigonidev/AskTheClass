package com.asktheclass.qa.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.asktheclass.IntegrationTest;
import com.asktheclass.ScriptedChatModel;
import com.asktheclass.ingestion.Segment;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A question gets a streamed answer grounded in what was said, with citations; the chat model
 * is called once per question, and not at all when nothing in the lecture is close to the
 * question.
 */
@IntegrationTest
class QuestionApiTest {

	private static final String SOURCE_URL = "https://ocw.mit.edu/lecture";

	/** One sentence per ten-second segment; chunks close along the way. */
	private static final List<String> SENTENCES = List.of(
			"Word embeddings map each word to a dense vector of numbers.",
			"Similar words end up with similar vectors in that space.",
			"Cosine similarity measures how close two word vectors are.",
			"Training on large text corpora shapes the embedding space.",
			"Each dimension of a vector captures some aspect of meaning.",
			"Word vectors can be added and subtracted like numbers.",
			"Attention lets the model weigh every token in the sentence.",
			"Each token builds a query, a key and a value.",
			"The softmax of query and key scores gives the attention weights.",
			"Multiple attention heads learn different relations between tokens.",
			// Last: still in the open chunk when the questions are asked.
			"Positional encoding adds order information to every token.");

	private static final long SENTENCE_MS = 10_000;

	private static final long POSITION_MS = SENTENCES.size() * SENTENCE_MS;

	@Autowired
	MockMvcTester mvc;

	@Autowired
	LectureService lectures;

	@Autowired
	SegmentIngestionService ingestion;

	@Autowired
	QuestionService questions;

	@Autowired
	ScriptedChatModel chatModel;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	JsonMapper json;

	@BeforeEach
	void resetModel() {
		chatModel.reset();
	}

	@Test
	void streamsAGroundedAnswerAndCitesOnlySpansFromThePrompt() {
		LectureId lecture = indexedLecture();
		chatModel.replyWith("Attention ", "weighs every token ", "[C1]", ", see also [C9].");

		UUID question = ask(lecture, "How does attention weigh the tokens?");
		List<Event> events = stream(question);

		assertThat(text(events)).isEqualTo("Attention weighs every token [C1], see also [C9].");
		JsonNode citations = only(events, "citations").get("citations");
		assertThat(citations).hasSize(1);
		JsonNode citation = citations.get(0);
		assertThat(citation.get("id").asString()).isEqualTo("C1");
		assertThat(citation.get("source").asString()).isEqualTo("STORED");
		assertThat(citation.get("endMs").asLong()).isLessThanOrEqualTo(POSITION_MS);
		long startSeconds = citation.get("startMs").asLong() / 1000;
		assertThat(citation.get("link").asString()).isEqualTo(SOURCE_URL + "#t=" + startSeconds);
		assertThat(citation.get("text").asString()).isNotBlank();
		// The cited span is the one the prompt numbered C1.
		assertThat(chatModel.lastPromptContaining("weigh the tokens"))
			.contains("[C1] " + citation.get("timestamp").asString() + " to ");

		JsonNode done = only(events, "done");
		assertThat(done.get("status").asString()).isEqualTo("ANSWERED");
		assertThat(done.get("promptTokens").asInt()).isPositive();
		assertThat(done.get("completionTokens").asInt()).isEqualTo(4);
		assertThat(events.getLast().name()).isEqualTo("done");
		assertThat(chatModel.callsContaining("weigh the tokens")).isEqualTo(1);

		Map<String, Object> row = row(question);
		assertThat(row).containsEntry("status", "ANSWERED")
			.containsEntry("model", ScriptedChatModel.MODEL)
			.containsEntry("has_embedding", true)
			.containsEntry("asked_at_ms", POSITION_MS);
	}

	@Test
	void answersNotCoveredWithoutCallingTheModelWhenNothingIsClose() {
		LectureId lecture = indexedLecture();

		UUID question = ask(lecture, "Which river crosses Paris?");
		List<Event> events = stream(question);

		assertThat(text(events)).isEqualTo(AnswerGenerator.NOT_COVERED_ANSWER);
		assertThat(only(events, "citations").get("citations")).isEmpty();
		assertThat(only(events, "done").get("status").asString()).isEqualTo("NOT_COVERED");
		assertThat(chatModel.callsContaining("Which river crosses Paris?")).isZero();
		assertThat(row(question)).containsEntry("status", "NOT_COVERED").containsEntry("has_embedding", true);
	}

	@Test
	void showsTheNotCoveredMessageWhenTheModelSaysTheSpansDoNotAnswer() {
		LectureId lecture = indexedLecture();
		chatModel.replyWith("NOT_", "COVERED");

		UUID question = ask(lecture, "How many attention heads does the next model use?");
		List<Event> events = stream(question);

		// The marker itself never reaches the client.
		assertThat(events).filteredOn(event -> event.name().equals("token"))
			.extracting(event -> event.data().get("text").asString())
			.containsExactly(AnswerGenerator.NOT_COVERED_ANSWER);
		JsonNode done = only(events, "done");
		assertThat(done.get("status").asString()).isEqualTo("NOT_COVERED");
		assertThat(done.get("completionTokens").asInt()).isEqualTo(2);
		assertThat(chatModel.callsContaining("How many attention heads")).isEqualTo(1);
	}

	@Test
	void failsWhenTheModelReturnsNoText() {
		LectureId lecture = indexedLecture();
		chatModel.replyWith(prompt -> Flux.empty());

		UUID question = ask(lecture, "How does attention weigh the tokens?");
		List<Event> events = stream(question);

		assertThat(text(events)).isEmpty();
		assertThat(only(events, "done").get("status").asString()).isEqualTo("FAILED");
		assertThat(row(question)).containsEntry("status", "FAILED");
	}

	@Test
	void citesWhatWasJustSaidBeforeItIsAChunk() {
		LectureId lecture = indexedLecture();

		UUID question = ask(lecture, "What does positional encoding add?");
		List<Event> events = stream(question);

		JsonNode citation = only(events, "citations").get("citations").get(0);
		assertThat(citation.get("source").asString()).isEqualTo("RECENT");
		assertThat(citation.get("chunkId").isNull()).isTrue();
		// Recent speech runs from the end of the last indexed chunk to the question.
		assertThat(citation.get("endMs").asLong()).isEqualTo(POSITION_MS);
		assertThat(citation.get("startMs").asLong()).isLessThanOrEqualTo(POSITION_MS - SENTENCE_MS);
		assertThat(chatModel.lastPromptContaining("positional encoding add"))
			.contains("[C1] " + citation.get("timestamp").asString() + " to 00:01:50, just said:")
			.contains("Positional encoding adds order information");
	}

	@Test
	void answersWithWhatWasSaidWhenTheQuestionWasAsked() {
		LectureId lecture = indexedLecture();

		MvcTestResult posted = post(lecture, "student-1", """
				{"text": "How does attention weigh the tokens?"}
				""");
		// The lecture goes on before the stream is opened.
		ingestion.ingest(lecture, LectureFeed.EXTERNAL, new Segment(POSITION_MS, POSITION_MS + SENTENCE_MS,
				"Attention weighs the tokens again in every transformer layer."));
		List<Event> events = stream(questionId(posted));

		assertThat(posted).bodyJson().extractingPath("askedAtMs").asNumber().isEqualTo((int) POSITION_MS);
		assertThat(only(events, "done").get("status").asString()).isEqualTo("ANSWERED");
		assertThat(chatModel.lastPromptContaining("weigh the tokens")).doesNotContain("every transformer layer");
		assertThat(row(questionId(posted))).containsEntry("asked_at_ms", POSITION_MS);
	}

	@Test
	void callsTheModelOnceHoweverManyTimesTheStreamIsOpened() throws Exception {
		LectureId lecture = indexedLecture();
		CompletableFuture<Void> gate = new CompletableFuture<>();
		chatModel.replyWith(prompt -> Flux.concat(Flux.just("Embeddings "),
				Mono.fromFuture(gate).thenMany(Flux.just("map words to vectors [C1]."))));

		UUID question = ask(lecture, "What do word embeddings map?");
		// A first client reads the first token and leaves.
		AnswerEvent first = questions.stream(question).next().block(Duration.ofSeconds(10));
		// A second client connects mid-answer.
		CompletableFuture<List<AnswerEvent>> second = questions.stream(question).collectList().toFuture();
		gate.complete(null);

		assertThat(first).isEqualTo(new AnswerEvent.Token("Embeddings "));
		assertThat(second.get()).first().isEqualTo(first);
		assertThat(second.get().getLast()).isInstanceOf(AnswerEvent.Done.class);
		// A third client opens the stream after the end: it is served from the database.
		assertThat(text(stream(question))).isEqualTo("Embeddings map words to vectors [C1].");
		assertThat(chatModel.callsContaining("What do word embeddings map?")).isEqualTo(1);
	}

	@Test
	void rejectsInvalidQuestions() {
		LectureId lecture = indexedLecture();

		assertThat(mvc.post()
			.uri("/lectures/{id}/questions", lecture.value())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"text\": \"Why?\"}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(post(lecture, "student 1", "{\"text\": \"Why?\"}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(post(lecture, "student-1", "{\"text\": \"  \"}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(post(LectureId.random(), "student-1", "{\"text\": \"Why?\"}")).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri("/questions/{id}/stream", UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
	}

	private UUID ask(LectureId lecture, String text) {
		MvcTestResult result = post(lecture, "student-1", json.writeValueAsString(Map.of("text", text)));
		assertThat(result).hasStatus(HttpStatus.ACCEPTED);
		return questionId(result);
	}

	private MvcTestResult post(LectureId lecture, String studentId, String body) {
		return mvc.post()
			.uri("/lectures/{id}/questions", lecture.value())
			.header("X-Student-Id", studentId)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	private UUID questionId(MvcTestResult result) {
		return UUID.fromString(json.readTree(result.getResponse().getContentAsByteArray()).get("questionId").asString());
	}

	/** Opens the answer stream and reads it to the end. */
	private List<Event> stream(UUID question) {
		MvcTestResult result = mvc.get()
			.uri("/questions/{id}/stream", question)
			.accept(MediaType.TEXT_EVENT_STREAM)
			.exchange(Duration.ofSeconds(10));
		assertThat(result).hasStatusOk();
		List<Event> events = new ArrayList<>();
		for (String block : new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8).split("\n\n")) {
			String name = null;
			StringBuilder data = new StringBuilder();
			for (String line : block.split("\n")) {
				if (line.startsWith("event:")) {
					name = line.substring("event:".length()).strip();
				}
				else if (line.startsWith("data:")) {
					data.append(line.substring("data:".length()));
				}
			}
			if (name != null) {
				events.add(new Event(name, json.readTree(data.toString())));
			}
		}
		return events;
	}

	private static String text(List<Event> events) {
		StringBuilder text = new StringBuilder();
		events.stream()
			.filter(event -> event.name().equals("token"))
			.forEach(event -> text.append(event.data().get("text").asString()));
		return text.toString();
	}

	private static String text(Flux<AnswerEvent> events) {
		return events.ofType(AnswerEvent.Token.class).map(AnswerEvent.Token::text).reduce("", String::concat).block();
	}

	private static JsonNode only(List<Event> events, String name) {
		List<Event> matching = events.stream().filter(event -> event.name().equals(name)).toList();
		assertThat(matching).hasSize(1);
		return matching.getFirst().data();
	}

	private Map<String, Object> row(UUID question) {
		return jdbc.sql("""
				SELECT status, model, asked_at_ms, embedding IS NOT NULL AS has_embedding FROM question WHERE id = :id
				""").param("id", question).query().singleRow();
	}

	/**
	 * A lecture fed one sentence per ten-second segment, with every closed chunk indexed. The
	 * last sentence stays in the open chunk.
	 */
	private LectureId indexedLecture() {
		LectureId id = lectures.create("Questions", SOURCE_URL).id();
		lectures.start(id, LectureFeed.EXTERNAL);
		for (int i = 0; i < SENTENCES.size(); i++) {
			ingestion.ingest(id, LectureFeed.EXTERNAL,
					new Segment(i * SENTENCE_MS, (i + 1) * SENTENCE_MS, SENTENCES.get(i)));
		}
		await().atMost(Duration.ofSeconds(30)).until(() -> {
			long chunks = count("chunk", id);
			return chunks > 0 && count("chunk_embedding", id) == chunks;
		});
		return id;
	}

	private long count(String table, LectureId id) {
		return jdbc.sql("SELECT count(*) FROM " + table + " WHERE lecture_id = :id")
			.param("id", id.value())
			.query(Long.class)
			.single();
	}

	record Event(String name, JsonNode data) {
	}

}
