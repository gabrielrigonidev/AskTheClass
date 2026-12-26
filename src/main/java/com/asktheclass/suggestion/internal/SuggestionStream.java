package com.asktheclass.suggestion.internal;

import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.LiveStreams;
import com.asktheclass.suggestion.QuestionsSuggested;
import com.asktheclass.suggestion.SuggestedQuestion;
import com.asktheclass.suggestion.SuggestionService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import reactor.core.publisher.Flux;

/**
 * Streams a lecture's suggested questions to the floating panel: those already stored, then
 * each new one as soon as it is committed.
 */
@Component
class SuggestionStream {

	private final LiveStreams<SuggestedQuestion> live = new LiveStreams<>();

	private final LectureService lectures;

	private final SuggestionService suggestions;

	SuggestionStream(LectureService lectures, SuggestionService suggestions) {
		this.lectures = lectures;
		this.suggestions = suggestions;
	}

	/**
	 * Fails at once if the lecture does not exist. The live feed is subscribed before the
	 * stored suggestions are read, so one written in between is not missed; one that arrives
	 * both ways is sent once.
	 */
	Flux<SuggestedQuestion> stream(LectureId lectureId) {
		lectures.get(lectureId);
		Flux<SuggestedQuestion> stored = Flux.defer(() -> Flux.fromIterable(suggestions.list(lectureId)));
		return Flux.merge(live.next(lectureId), stored).distinct(SuggestedQuestion::id);
	}

	/** Runs after the questions are committed, in the thread that wrote them. */
	@TransactionalEventListener
	void on(QuestionsSuggested suggested) {
		suggested.questions().forEach(question -> live.emit(suggested.lectureId(), question));
	}

}
