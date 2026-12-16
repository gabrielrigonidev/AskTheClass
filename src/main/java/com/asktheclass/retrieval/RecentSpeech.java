package com.asktheclass.retrieval;

import java.util.Objects;

/**
 * What the lecturer said after the last indexed chunk, searched as one extra candidate so
 * a question about something said seconds ago still finds it.
 */
public record RecentSpeech(long startMs, long endMs, String text) {

	public RecentSpeech {
		Objects.requireNonNull(text, "text must not be null");
		if (text.isBlank()) {
			throw new IllegalArgumentException("text must not be blank");
		}
		if (endMs < startMs) {
			throw new IllegalArgumentException("endMs (" + endMs + ") must not be before startMs (" + startMs + ")");
		}
	}

}
