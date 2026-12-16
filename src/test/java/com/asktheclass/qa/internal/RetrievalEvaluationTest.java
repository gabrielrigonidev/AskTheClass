package com.asktheclass.qa.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;

import com.asktheclass.TestReplayConfiguration;
import com.asktheclass.TestcontainersConfiguration;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.retrieval.ChunkSearch;
import com.asktheclass.retrieval.RecentSpeech;
import com.asktheclass.retrieval.RetrievedChunk;
import com.asktheclass.retrieval.SearchRequest;
import com.asktheclass.retrieval.SearchResult;
import com.asktheclass.shared.AskTheClassProperties;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.Timestamps;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import reactor.core.publisher.Sinks;
import tools.jackson.databind.json.JsonMapper;

/**
 * Measures retrieval and answers on a real lecture with the real models, and writes the
 * results to {@code docs/eval-results.md}. Not part of the normal build: run it with
 * {@code ./mvnw test -Dgroups=eval} and {@code OPENAI_API_KEY} set. It costs a few cents.
 * <p>
 * The whole lecture is replayed at once; each question is then searched and answered at its
 * own lecture position, which gives the same candidates as asking it live, because every
 * search only sees what had been said by then. With {@code -Deval.answers=false} only
 * retrieval is measured, with no chat call, to compare chunk sizes
 * ({@code -Dasktheclass.chunking.target-tokens=400}).
 */
@Tag("eval")
@EnabledIfEnvironmentVariable(named = "OPENAI_API_KEY", matches = ".+")
@SpringBootTest(properties = "asktheclass.summary.block-minutes=60")
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, TestReplayConfiguration.class })
class RetrievalEvaluationTest {

	private static final Path DATASET = Path.of("datasets/eval/mit-15773-sp24-lec06-embeddings.json");

	private static final Path LECTURE = Path.of("datasets/lectures/mit-15773-sp24-lec06-embeddings.vtt");

	private static final Path RESULTS = Path.of("docs/eval-results.md");

	private static final String SOURCE_URL = "https://ocw.mit.edu/courses/15-773-hands-on-deep-learning-spring-2024/resources/15773-sp24-lecture-6-version-2_mp4/";

	private static final double[] THRESHOLDS = { 0.60, 0.65, 0.70, 0.75, 0.80, 0.85 };

	private static final String ROWS_START = "<!-- retrieval-rows:start -->";

	private static final String ROWS_END = "<!-- retrieval-rows:end -->";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	JsonMapper json;

	@Autowired
	ChunkSearch search;

	@Autowired
	SegmentIngestionService ingestion;

	@Autowired
	AnswerGenerator generator;

	@Autowired
	QuestionRepository questions;

	@Autowired
	AskTheClassProperties properties;

	@Autowired
	Environment environment;

	@Test
	void evaluate() throws Exception {
		Dataset dataset = json.readValue(Files.readString(DATASET), Dataset.class);
		boolean answers = !"false".equals(System.getProperty("eval.answers"));
		LectureId lecture = replay();

		List<Result> results = new ArrayList<>();
		for (Item item : dataset.items()) {
			results.add(evaluate(lecture, item, answers));
		}

		// The core rule: nothing is retrieved before the lecturer says it.
		assertThat(results).filteredOn(result -> result.item().early()).allSatisfy(result -> {
			assertThat(result.rank()).isZero();
			assertThat(result.citesAnswer()).isFalse();
		});
		writeReport(results, answers);
	}

	/** Replays the whole lecture at once and waits until every chunk is embedded. */
	private LectureId replay() throws Exception {
		MvcTestResult created = mvc.post()
			.uri("/lectures")
			.contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(Map.of("title", "Evaluation", "sourceUrl", SOURCE_URL)))
			.exchange();
		assertThat(created).hasStatus(HttpStatus.CREATED);
		UUID id = UUID.fromString(json.readTree(created.getResponse().getContentAsByteArray()).get("id").asString());
		MockMultipartFile file = new MockMultipartFile("file", "lecture.vtt", "text/vtt", Files.readAllBytes(LECTURE));
		assertThat(mvc.post().uri("/lectures/{id}/simulate?speed=1000", id).multipart().file(file))
			.hasStatus(HttpStatus.ACCEPTED);
		await().atMost(Duration.ofMinutes(5)).pollInterval(Duration.ofSeconds(2)).until(() -> {
			String status = jdbc.sql("SELECT status FROM lecture WHERE id = :id").param("id", id).query(String.class).single();
			long chunks = count("chunk", id);
			return "FINISHED".equals(status) && chunks > 0 && count("chunk_embedding", id) == chunks;
		});
		return LectureId.of(id);
	}

	private Result evaluate(LectureId lecture, Item item, boolean answers) {
		long started = System.nanoTime();
		RecentSpeech recent = recentSpeech(lecture, item.askedAtMs());
		SearchResult found = search.search(new SearchRequest(lecture, item.question(), item.askedAtMs(),
				properties.retrieval().topK(), recent));
		int rank = 0;
		for (int i = 0; i < found.chunks().size() && rank == 0; i++) {
			RetrievedChunk chunk = found.chunks().get(i);
			if (item.overlaps(chunk.startMs(), chunk.endMs())) {
				rank = i + 1;
			}
		}
		double nearest = nearestStoredDistance(lecture, found.questionEmbedding(), item.askedAtMs());
		if (!answers) {
			return new Result(lecture, item, rank, nearest, null, false, null, 0);
		}

		Question question = Question.pending(lecture, "eval", item.askedAtMs(), item.question());
		questions.insert(question);
		Sinks.Many<AnswerEvent> sink = Sinks.many().replay().all();
		long answerStarted = System.nanoTime();
		generator.generate(question, sink);
		long answerMs = (System.nanoTime() - answerStarted) / 1_000_000;
		List<AnswerEvent> events = sink.asFlux().collectList().block(Duration.ofSeconds(5));
		AnswerEvent.Done done = (AnswerEvent.Done) events.getLast();
		List<Citation> citations = events.stream()
			.filter(AnswerEvent.Citations.class::isInstance)
			.map(event -> ((AnswerEvent.Citations) event).citations())
			.findFirst()
			.orElse(List.of());
		boolean citesAnswer = citations.stream().anyMatch(citation -> item.overlaps(citation.startMs(), citation.endMs()));
		return new Result(lecture, item, rank, nearest, done.status(), citesAnswer, done.promptTokens(),
				answerMs + (answerStarted - started) / 1_000_000);
	}

	/** As the qa module builds it: what was said after the last indexed chunk, up to the question. */
	private RecentSpeech recentSpeech(LectureId lecture, long askedAtMs) {
		long indexedUpToMs = search.indexedUpToMs(lecture, askedAtMs);
		return ingestion.textBetween(lecture, indexedUpToMs, askedAtMs, properties.retrieval().recentMaxTokens())
			.map(excerpt -> new RecentSpeech(excerpt.startMs(), excerpt.endMs(), excerpt.text()))
			.orElse(null);
	}

	/** Distance of the nearest stored chunk said by the question's position, with no threshold. */
	private double nearestStoredDistance(LectureId lecture, float[] question, long askedAtMs) {
		StringBuilder vector = new StringBuilder("[");
		for (int i = 0; i < question.length; i++) {
			vector.append(i > 0 ? "," : "").append(question[i]);
		}
		Double distance = jdbc.sql("""
				SELECT min(embedding <=> CAST(:question AS vector)) FROM chunk_embedding
				WHERE lecture_id = :lectureId AND end_ms <= :askedAtMs
				""")
			.param("question", vector.append(']').toString())
			.param("lectureId", lecture.value())
			.param("askedAtMs", askedAtMs)
			.query(Double.class)
			.single();
		return (distance != null) ? distance : 2.0;
	}

	private long count(String table, UUID lectureId) {
		return jdbc.sql("SELECT count(*) FROM " + table + " WHERE lecture_id = :id")
			.param("id", lectureId)
			.query(Long.class)
			.single();
	}

	// Report

	private void writeReport(List<Result> results, boolean answers) throws Exception {
		int chunkTokens = properties.chunking().targetTokens();
		Map<Integer, String> rows = existingRetrievalRows();
		rows.put(chunkTokens, retrievalRow(chunkTokens, results, chunkCount(results)));
		String rowsBlock = ROWS_START + "\n" + String.join("\n", rows.values()) + "\n" + ROWS_END;

		if (!answers && Files.exists(RESULTS)) {
			String current = Files.readString(RESULTS);
			int start = current.indexOf(ROWS_START);
			int end = current.indexOf(ROWS_END) + ROWS_END.length();
			Files.writeString(RESULTS, current.substring(0, start) + rowsBlock + current.substring(end),
					StandardCharsets.UTF_8);
			return;
		}
		Files.writeString(RESULTS, fullReport(results, answers, rowsBlock), StandardCharsets.UTF_8);
	}

	private Map<Integer, String> existingRetrievalRows() throws Exception {
		Map<Integer, String> rows = new TreeMap<>();
		if (!Files.exists(RESULTS)) {
			return rows;
		}
		String current = Files.readString(RESULTS);
		int start = current.indexOf(ROWS_START);
		int end = current.indexOf(ROWS_END);
		if (start < 0 || end < 0) {
			return rows;
		}
		for (String line : current.substring(start + ROWS_START.length(), end).strip().split("\n")) {
			String[] cells = line.split("\\|");
			if (cells.length > 2) {
				rows.put(Integer.parseInt(cells[1].strip()), line.strip());
			}
		}
		return rows;
	}

	private String retrievalRow(int chunkTokens, List<Result> results, long chunks) {
		List<Result> answerable = results.stream().filter(result -> result.item().answerable()).toList();
		double mrr = answerable.stream().mapToDouble(result -> result.rank() > 0 ? 1.0 / result.rank() : 0).average().orElse(0);
		return format("| %d | %d | %s | %s | %s | %.3f |", chunkTokens, chunks, share(answerable, hitAt(1)),
				share(answerable, hitAt(3)), share(answerable, hitAt(5)), mrr);
	}

	/** Chunks of the evaluated lecture: the questions were all asked about it. */
	private long chunkCount(List<Result> results) {
		return results.isEmpty() ? 0 : count("chunk_embedding", results.getFirst().lecture().value());
	}

	private static Predicate<Result> hitAt(int k) {
		return result -> result.rank() > 0 && result.rank() <= k;
	}

	private String fullReport(List<Result> results, boolean answers, String rowsBlock) {
		List<Result> answerable = results.stream().filter(result -> result.item().answerable()).toList();
		List<Result> early = results.stream().filter(result -> result.item().early()).toList();
		List<Result> offTopic = results.stream().filter(result -> result.item().offTopic()).toList();
		StringBuilder report = new StringBuilder();
		report.append(format("""
				# Evaluation results

				Written by `RetrievalEvaluationTest` (`./mvnw test -Dgroups=eval`, with `OPENAI_API_KEY`) on %s.

				- Lecture: MIT 15.773 lecture 6, "Deep Learning for Natural Language: Embeddings" (1 h 18 min).
				- Questions: [`datasets/eval/mit-15773-sp24-lec06-embeddings.json`](../datasets/eval/mit-15773-sp24-lec06-embeddings.json). %d questions with the span that answers them annotated, each asked one minute after that span ends; %d of them asked again two minutes before the span starts, when the lecture has not covered them yet; %d off-topic questions asked at the end.
				- Models: `%s` for embeddings, `%s` for answers. Top-k %d, `max-distance` %.2f, recent speech up to %d tokens.

				## Retrieval

				Questions asked after their answer. A hit is a retrieved span (stored chunk or recent speech) that overlaps the annotated answer; hit@k counts questions with a hit among the first k candidates, MRR averages 1/rank of the first hit.

				| Chunk size (tokens) | Chunks in the lecture | hit@1 | hit@3 | hit@5 | MRR |
				| --- | --- | --- | --- | --- | --- |
				""", LocalDate.now(), answerable.size(), early.size(), offTopic.size(),
				environment.getProperty("spring.ai.openai.embedding.options.model"),
				environment.getProperty("spring.ai.openai.chat.options.model"), properties.retrieval().topK(),
				properties.retrieval().maxDistance(), properties.retrieval().recentMaxTokens()));
		report.append(rowsBlock).append("\n\n");
		report.append(format("Questions asked before their answer never retrieved it: %d of %d had no overlapping candidate.\n\n",
				early.stream().filter(result -> result.rank() == 0).count(), early.size()));

		if (answers) {
			report.append(format("""
					## Answers

					Chunk size %d. The chat model sees the candidates and replies `NOT_COVERED` when they do not answer the question (ADR 0011).

					| Questions | Expected | Answered | Answered citing the annotated span | Not covered | Failed |
					| --- | --- | --- | --- | --- | --- |
					""", properties.chunking().targetTokens()));
			report.append(answerRow(format("Asked after the answer (%d)", answerable.size()), "answered", answerable));
			report.append(answerRow(format("Asked before the answer (%d)", early.size()), "not covered", early));
			report.append(answerRow(format("Off-topic (%d)", offTopic.size()), "not covered", offTopic));
			long noChatCall = results.stream()
				.filter(result -> result.status() == QuestionStatus.NOT_COVERED && result.promptTokens() == null)
				.count();
			report.append(format("""

					%d questions were answered "not covered yet" by the `max-distance` pre-filter, with no chat call. Median time from question to stored answer: %d ms.

					""", noChatCall, medianMs(results)));
		}

		report.append("""
				## `max-distance` calibration

				Distance from each question to the nearest stored chunk said by then, with no threshold. A question whose nearest chunk is beyond `max-distance` (and no recent speech within it) gets "not covered yet" without a chat call.

				| max-distance | Answerable questions kept | Asked before the answer, kept | Off-topic dropped |
				| --- | --- | --- | --- |
				""");
		for (double threshold : THRESHOLDS) {
			Predicate<Result> kept = result -> result.nearestDistance() <= threshold;
			report.append(format("| %.2f | %s | %s | %s |\n", threshold, share(answerable, kept), share(early, kept),
					share(offTopic, kept.negate())));
		}

		report.append("""

				## Per question

				| Id | Question | Asked at | Answer span | Rank | Nearest distance | Status | Cites the span |
				| --- | --- | --- | --- | --- | --- | --- | --- |
				""");
		for (Result result : results) {
			Item item = result.item();
			String span = item.answerStartMs() != null
					? Timestamps.format(item.answerStartMs()) + " to " + Timestamps.format(item.answerEndMs()) : "none";
			report.append(format("| %s | %s | %s | %s | %s | %.3f | %s | %s |\n", item.id(), item.question(),
					Timestamps.format(item.askedAtMs()), span, result.rank() > 0 ? result.rank() : "-",
					result.nearestDistance(), result.status() != null ? result.status() : "-",
					result.citesAnswer() ? "yes" : "-"));
		}
		return report.toString();
	}

	private static String answerRow(String label, String expected, List<Result> results) {
		return format("| %s | %s | %d | %d | %d | %d |\n", label, expected,
				results.stream().filter(result -> result.status() == QuestionStatus.ANSWERED).count(),
				results.stream().filter(Result::citesAnswer).count(),
				results.stream().filter(result -> result.status() == QuestionStatus.NOT_COVERED).count(),
				results.stream().filter(result -> result.status() == QuestionStatus.FAILED).count());
	}

	private static long medianMs(List<Result> results) {
		long[] times = results.stream().mapToLong(Result::elapsedMs).sorted().toArray();
		return times.length == 0 ? 0 : times[times.length / 2];
	}

	/** Formats numbers the same way whatever the machine's locale. */
	private static String format(String template, Object... args) {
		return String.format(Locale.ROOT, template, args);
	}

	private static String share(List<Result> results, Predicate<Result> condition) {
		if (results.isEmpty()) {
			return "-";
		}
		long matching = results.stream().filter(condition).count();
		return format("%.2f (%d/%d)", (double) matching / results.size(), matching, results.size());
	}

	record Dataset(String lecture, String description, List<Item> items) {
	}

	record Item(String id, String question, long askedAtMs, Long answerStartMs, Long answerEndMs, String expected) {

		boolean answerable() {
			return "ANSWERED".equals(expected);
		}

		boolean early() {
			return "NOT_COVERED".equals(expected) && answerStartMs != null;
		}

		boolean offTopic() {
			return answerStartMs == null;
		}

		boolean overlaps(long startMs, long endMs) {
			return answerStartMs != null && startMs < answerEndMs && endMs > answerStartMs;
		}

	}

	record Result(LectureId lecture, Item item, int rank, double nearestDistance, QuestionStatus status, boolean citesAnswer,
			Integer promptTokens, long elapsedMs) {
	}

}
