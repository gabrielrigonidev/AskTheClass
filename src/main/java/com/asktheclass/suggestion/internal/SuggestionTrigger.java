package com.asktheclass.suggestion.internal;

import com.asktheclass.ingestion.ChunkCreated;
import com.asktheclass.shared.AskTheClassProperties;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;

/**
 * Starts the rounds of suggestions: a chunk that ends past a window's end means everything
 * said in that window is stored.
 */
@Component
class SuggestionTrigger {

	private final QuestionSuggester suggester;

	private final boolean enabled;

	SuggestionTrigger(QuestionSuggester suggester, AskTheClassProperties properties) {
		this.suggester = suggester;
		this.enabled = properties.suggestions().enabled();
	}

	/** Runs with no transaction, so no connection is held while the models are called. */
	@ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
	void on(ChunkCreated chunk) {
		if (enabled) {
			suggester.suggestUpTo(chunk.lectureId(), chunk.endMs());
		}
	}

}
