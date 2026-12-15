package com.asktheclass.shared;

/**
 * Formats lecture positions, given in milliseconds, as {@code hh:mm:ss}.
 */
public final class Timestamps {

	private Timestamps() {
	}

	public static String format(long positionMs) {
		if (positionMs < 0) {
			throw new IllegalArgumentException("positionMs must not be negative: " + positionMs);
		}
		long seconds = positionMs / 1000;
		return "%02d:%02d:%02d".formatted(seconds / 3600, seconds % 3600 / 60, seconds % 60);
	}

}
