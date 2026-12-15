package com.asktheclass.ingestion;

import java.util.Objects;

/**
 * A piece of transcript: what was said between {@code startMs} and {@code endMs}.
 */
public record Segment(long startMs, long endMs, String text) {

	public Segment {
		Objects.requireNonNull(text, "text must not be null");
		if (startMs < 0) {
			throw new IllegalArgumentException("startMs must not be negative: " + startMs);
		}
		if (endMs < startMs) {
			throw new IllegalArgumentException("endMs (" + endMs + ") must not be before startMs (" + startMs + ")");
		}
		text = text.strip();
		if (text.isEmpty()) {
			throw new IllegalArgumentException("text must not be blank");
		}
	}

}
