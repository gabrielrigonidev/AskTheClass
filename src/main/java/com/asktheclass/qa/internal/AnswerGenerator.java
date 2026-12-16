package com.asktheclass.qa.internal;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.retrieval.ChunkSearch;
import com.asktheclass.retrieval.RecentSpeech;
import com.asktheclass.retrieval.SearchRequest;
import com.asktheclass.retrieval.SearchResult;
import com.asktheclass.shared.AskTheClassProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Sinks;

/**
 * Generates the answer to one question, on its own thread: search, prompt, model stream,
 * citations, then the stored result.
 * <p>
 * No database transaction is open while a model is called: each read and write is a single
 * short statement, so a slow model never holds a connection.
 */
@Component
class AnswerGenerator {

	/** Shown, and stored, when the lecture has not covered the subject yet. */
	static final String NOT_COVERED_ANSWER = "The lecture has not covered this yet.";

	private static final Duration MODEL_TIMEOUT = Duration.ofSeconds(90);

	private static final Logger log = LoggerFactory.getLogger(AnswerGenerator.class);

	private final LectureService lectures;

	private final SegmentIngestionService ingestion;

	private final ChunkSearch search;

	private final ChatClient chat;

	private final QuestionRepository questions;

	private final AnswerStreams streams;

	private final PromptBuilder prompts = new PromptBuilder();

	private final CitationResolver citations = new CitationResolver();

	private final int topK;

	private final int recentMaxTokens;

	AnswerGenerator(LectureService lectures, SegmentIngestionService ingestion, ChunkSearch search,
			ChatClient.Builder chat, QuestionRepository questions, AnswerStreams streams,
			AskTheClassProperties properties) {
		this.lectures = lectures;
		this.ingestion = ingestion;
		this.search = search;
		this.chat = chat.build();
		this.questions = questions;
		this.streams = streams;
		this.topK = properties.retrieval().topK();
		this.recentMaxTokens = properties.retrieval().recentMaxTokens();
	}

	void generate(Question question, Sinks.Many<AnswerEvent> sink) {
		Outcome outcome;
		try {
			outcome = answer(question, sink);
		}
		catch (RuntimeException ex) {
			log.error("Could not answer question {}", question.id(), ex);
			outcome = Outcome.failed();
		}
		complete(question.id(), outcome, sink);
	}

	private Outcome answer(Question question, Sinks.Many<AnswerEvent> sink) {
		SearchResult found = search.search(new SearchRequest(question.lectureId(), question.text(),
				question.askedAtMs(), topK, recentSpeech(question)));
		if (found.chunks().isEmpty()) {
			emit(sink, new AnswerEvent.Token(NOT_COVERED_ANSWER));
			return Outcome.notCovered(found.questionEmbedding(), null, null, null);
		}

		PromptBuilder.BuiltPrompt prompt = prompts.build(question.text(), found.chunks());
		NotCoveredFilter filter = new NotCoveredFilter();
		StringBuilder answer = new StringBuilder();
		ModelCall call = new ModelCall();
		chat.prompt().system(prompt.system()).user(prompt.user()).stream().chatResponse().doOnNext(response -> {
			call.record(response);
			stream(filter.accept(textOf(response)), answer, sink);
		}).timeout(MODEL_TIMEOUT).blockLast();
		stream(filter.finish(), answer, sink);

		if (filter.notCovered()) {
			emit(sink, new AnswerEvent.Token(NOT_COVERED_ANSWER));
			return Outcome.notCovered(found.questionEmbedding(), call.model, call.promptTokens, call.completionTokens);
		}
		if (answer.toString().isBlank()) {
			// For example, a completion-token cap spent on reasoning before any text.
			log.warn("The model returned no text for question {}", question.id());
			return new Outcome(QuestionStatus.FAILED, null, List.of(), found.questionEmbedding(), call.model,
					call.promptTokens, call.completionTokens);
		}
		String sourceUrl = lectures.get(question.lectureId()).sourceUrl();
		List<Citation> cited = citations.resolve(answer.toString(), prompt.spans(), sourceUrl);
		return new Outcome(QuestionStatus.ANSWERED, answer.toString().strip(), cited, found.questionEmbedding(),
				call.model, call.promptTokens, call.completionTokens);
	}

	/**
	 * What was said after the last chunk indexed by the time the question was asked: the open
	 * chunk and chunks not embedded yet.
	 */
	private RecentSpeech recentSpeech(Question question) {
		long indexedUpToMs = search.indexedUpToMs(question.lectureId(), question.askedAtMs());
		return ingestion.textBetween(question.lectureId(), indexedUpToMs, question.askedAtMs(), recentMaxTokens)
			.map(excerpt -> new RecentSpeech(excerpt.startMs(), excerpt.endMs(), excerpt.text()))
			.orElse(null);
	}

	/**
	 * Stores the outcome, then sends the citations and {@code done}, then closes the stream: a
	 * client finds the answer in the stream until it is stored, and in the database after.
	 */
	private void complete(UUID questionId, Outcome outcome, Sinks.Many<AnswerEvent> sink) {
		QuestionStatus status = outcome.status();
		try {
			questions.complete(questionId, status, outcome.answer(), outcome.citations(), outcome.embedding(),
					outcome.model(), outcome.promptTokens(), outcome.completionTokens());
		}
		catch (RuntimeException ex) {
			log.error("Could not store the answer to question {}", questionId, ex);
			status = QuestionStatus.FAILED;
		}
		emit(sink, new AnswerEvent.Citations(status == QuestionStatus.ANSWERED ? outcome.citations() : List.of()));
		emit(sink, new AnswerEvent.Done(status, outcome.promptTokens(), outcome.completionTokens()));
		sink.tryEmitComplete();
		streams.close(questionId);
	}

	private static void stream(String text, StringBuilder answer, Sinks.Many<AnswerEvent> sink) {
		if (!text.isEmpty()) {
			answer.append(text);
			emit(sink, new AnswerEvent.Token(text));
		}
	}

	private static void emit(Sinks.Many<AnswerEvent> sink, AnswerEvent event) {
		sink.emitNext(event, Sinks.EmitFailureHandler.FAIL_FAST);
	}

	private static String textOf(ChatResponse response) {
		Generation result = response.getResult();
		if (result == null || result.getOutput() == null || result.getOutput().getText() == null) {
			return "";
		}
		return result.getOutput().getText();
	}

	/** Model name and token counts, as the stream reports them (usage comes in the last chunk). */
	private static final class ModelCall {

		private String model;

		private Integer promptTokens;

		private Integer completionTokens;

		void record(ChatResponse response) {
			if (response.getMetadata() == null) {
				return;
			}
			String name = response.getMetadata().getModel();
			if (name != null && !name.isBlank()) {
				model = name;
			}
			Usage usage = response.getMetadata().getUsage();
			if (usage != null && usage.getTotalTokens() != null && usage.getTotalTokens() > 0) {
				promptTokens = usage.getPromptTokens();
				completionTokens = usage.getCompletionTokens();
			}
		}

	}

	private record Outcome(QuestionStatus status, String answer, List<Citation> citations, float[] embedding,
			String model, Integer promptTokens, Integer completionTokens) {

		static Outcome notCovered(float[] embedding, String model, Integer promptTokens, Integer completionTokens) {
			return new Outcome(QuestionStatus.NOT_COVERED, NOT_COVERED_ANSWER, List.of(), embedding, model,
					promptTokens, completionTokens);
		}

		static Outcome failed() {
			return new Outcome(QuestionStatus.FAILED, null, List.of(), null, null, null, null);
		}

	}

}
