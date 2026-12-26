package com.asktheclass.suggestion.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a lecture into fixed-length windows, each one round of suggestions.
 */
record Windows(long windowMs) {

	Windows {
		if (windowMs <= 0) {
			throw new IllegalArgumentException("windowMs must be positive: " + windowMs);
		}
	}

	/** The windows from {@code fromIndex} on that had ended by {@code positionMs}. */
	List<Window> endedBy(long positionMs, int fromIndex) {
		List<Window> windows = new ArrayList<>();
		for (int index = Math.max(0, fromIndex); (index + 1) * windowMs <= positionMs; index++) {
			windows.add(new Window(index, index * windowMs, (index + 1) * windowMs));
		}
		return windows;
	}

	record Window(int index, long startMs, long endMs) {
	}

}
