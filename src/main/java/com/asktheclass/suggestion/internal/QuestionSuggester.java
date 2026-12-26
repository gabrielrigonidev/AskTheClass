package com.asktheclass.suggestion.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.Lecture;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.AskTheClassProperties;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.Timestamps;
import com.asktheclass.shared.VideoLinks;
import com.asktheclass.suggestion.QuestionsSuggested;
import com.asktheclass.suggestion.SuggestedQuestion;
import com.asktheclass.suggestion.SuggestionKind;
import com.asktheclass.summary.BlockSummary;
import com.asktheclass.summary.SummaryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs the rounds of suggestions of a lecture: one model call per window that has ended,
 * asking for questions a student could ask the lecturer about what was said in it.
 * <p>
 * A round claims its window first, so an event delivered twice never calls the model twice
 * for the same window. No transaction is open while the models are called; the questions
 * that are not repeats are stored and {@link QuestionsSuggested} published together, in a
 * short transaction afterwards. Rounds of one lecture can run at the same time; they store
 * one after the other, so each one compares its questions with those of the others.
 */
@Component
class QuestionSuggester {

	/** Earlier questions listed in the prompt, so the model does not suggest them again. */
	static final int EARLIER_IN_PROMPT = 10;

	/** Longest question kept: a longer one is not the short sentence the prompt asks for. */
	static final int MAX_QUESTION_CHARS = 300;

	/** A span id as the model may write it: S2, [S2], s2 or 2. */
	private static final Pattern SPAN_ID = Pattern.compile("\\[?\\s*S?(\\d{1,4})\\s*]?", Pattern.CASE_INSENSITIVE);

	private static final Logger log = LoggerFactory.getLogger(QuestionSuggester.class);

	private final LectureService lectures;

	private final SegmentIngestionService ingestion;

	private final SummaryService summaries;

	private final SuggestionRepository suggestions;

	private final ChatClient chat;

	private final EmbeddingModel embeddingModel;

	private final TransactionTemplate transaction;

	private final ApplicationEventPublisher events;

	private final Windows windows;

	private final int maxPerRound;

	private final double duplicateDistance;

	QuestionSuggester(LectureService lectures, SegmentIngestionService ingestion, SummaryService summaries,
			SuggestionRepository suggestions, ChatClient.Builder chat, EmbeddingModel embeddingModel,
			TransactionTemplate transaction, ApplicationEventPublisher events, AskTheClassProperties properties) {
		this.lectures = lectures;
		this.ingestion = ingestion;
		this.summaries = summaries;
		this.suggestions = suggestions;
		this.chat = chat.build();
		this.embeddingModel = embeddingModel;
		this.transaction = transaction;
		this.events = events;
		this.windows = new Windows(properties.suggestions().windowMs());
		this.maxPerRound = properties.suggestions().maxPerRound();
		this.duplicateDistance = properties.suggestions().duplicateDistance();
	}

	/** Runs a round for each window that had ended by {@code positionMs} and has none yet. */
	void suggestUpTo(LectureId lectureId, long positionMs) {
		for (Windows.Window window : windows.endedBy(positionMs, suggestions.nextRound(lectureId))) {
			if (suggestions.claim(lectureId, window)) {
				run(lectureId, window);
			}
		}
	}

	private void run(LectureId lectureId, Windows.Window window) {
		List<Span> spans = Span.of(ingestion.segmentsBetween(lectureId, window.startMs(), window.endMs()));
		if (spans.isEmpty()) {
			return;
		}
		Lecture lecture = lectures.get(lectureId);
		String user = SuggestionPrompt.user(lecture.topic(), latestSummary(lectureId, window.endMs()),
				suggestions.latestTexts(lectureId, EARLIER_IN_PROMPT), window, spans);
		ResponseEntity<ChatResponse, ModelReply> reply;
		try {
			reply = chat.prompt()
				.system(SuggestionPrompt.system(maxPerRound))
				.user(user)
				.call()
				.responseEntity(ModelReply.class);
		}
		catch (RuntimeException ex) {
			log.warn("No suggestions for round {} of lecture {}: {}", window.index(), lectureId, ex.toString());
			return;
		}
		List<Candidate> candidates = keep(reply.getEntity(), spans, maxPerRound);
		List<float[]> vectors = embed(candidates, lectureId, window);
		store(lectureId, window.index(), lecture.sourceUrl(), candidates, vectors, Call.of(reply.getResponse()));
	}

	/**
	 * Records the call, stores the candidates that are not repeats and publishes them, in one
	 * transaction that holds the lecture's lock: a round running at the same time waits, then
	 * sees these questions when it checks its own for repeats.
	 * @param vectors one per candidate, or none to store nothing
	 * @return the questions stored
	 */
	List<SuggestedQuestion> store(LectureId lectureId, int roundIndex, String sourceUrl, List<Candidate> candidates,
			List<float[]> vectors, Call call) {
		return transaction.execute(status -> {
			suggestions.lockLecture(lectureId);
			suggestions.recordCall(lectureId, roundIndex, call.model(), call.promptTokens(), call.completionTokens());
			List<SuggestedQuestion> stored = new ArrayList<>();
			for (int i = 0; i < vectors.size(); i++) {
				if (suggestions.nearestDistance(lectureId, vectors.get(i)) < duplicateDistance) {
					log.debug("Dropped a repeated suggestion: {}", candidates.get(i).text());
					continue;
				}
				SuggestedQuestion question = candidates.get(i).toQuestion(sourceUrl);
				suggestions.insert(lectureId, roundIndex, question, vectors.get(i));
				stored.add(question);
			}
			if (!stored.isEmpty()) {
				events.publishEvent(new QuestionsSuggested(lectureId, stored));
			}
			return stored;
		});
	}

	/**
	 * The questions of the reply worth keeping, at most {@code max}: those with some text, not
	 * too long, that cite a span of the prompt. Ids the prompt did not have are invented, and
	 * their questions dropped.
	 */
	static List<Candidate> keep(ModelReply reply, List<Span> spans, int max) {
		List<Candidate> kept = new ArrayList<>();
		if (reply == null || reply.questions() == null) {
			return kept;
		}
		for (ModelReply.Item item : reply.questions()) {
			if (kept.size() == max) {
				break;
			}
			if (item == null || item.question() == null || item.span() == null) {
				continue;
			}
			String text = item.question().strip().replaceAll("\\s+", " ");
			Matcher id = SPAN_ID.matcher(item.span().strip());
			if (text.isEmpty() || text.length() > MAX_QUESTION_CHARS || !id.matches()) {
				continue;
			}
			int index = Integer.parseInt(id.group(1)) - 1;
			if (index >= 0 && index < spans.size()) {
				kept.add(new Candidate(SuggestionKind.parse(item.kind()), text, spans.get(index)));
			}
		}
		return kept;
	}

	/** One vector per candidate; none, so nothing is stored, when the embedding call fails. */
	private List<float[]> embed(List<Candidate> candidates, LectureId lectureId, Windows.Window window) {
		if (candidates.isEmpty()) {
			return List.of();
		}
		try {
			return embeddingModel.embed(candidates.stream().map(Candidate::text).toList());
		}
		catch (RuntimeException ex) {
			log.warn("Suggestions of round {} of lecture {} not stored: {}", window.index(), lectureId, ex.toString());
			return List.of();
		}
	}

	private BlockSummary latestSummary(LectureId lectureId, long upToMs) {
		BlockSummary latest = null;
		for (BlockSummary summary : summaries.list(lectureId)) {
			if (summary.endMs() <= upToMs) {
				latest = summary;
			}
		}
		return latest;
	}

	/** The model and token counts of a round's call, as the response reports them. */
	record Call(String model, Integer promptTokens, Integer completionTokens) {

		static Call of(ChatResponse response) {
			ChatResponseMetadata metadata = (response != null) ? response.getMetadata() : null;
			Usage usage = (metadata != null) ? metadata.getUsage() : null;
			String model = (metadata != null && metadata.getModel() != null && !metadata.getModel().isBlank())
					? metadata.getModel() : "unknown";
			return new Call(model, (usage != null) ? usage.getPromptTokens() : null,
					(usage != null) ? usage.getCompletionTokens() : null);
		}

	}

	record Candidate(SuggestionKind kind, String text, Span span) {

		SuggestedQuestion toQuestion(String sourceUrl) {
			return new SuggestedQuestion(UUID.randomUUID(), kind, text, span.startMs(), span.endMs(),
					Timestamps.format(span.startMs()), span.text(), VideoLinks.at(sourceUrl, span.startMs()), null);
		}

	}

}
