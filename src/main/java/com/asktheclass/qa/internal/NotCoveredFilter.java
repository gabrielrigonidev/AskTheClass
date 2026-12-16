package com.asktheclass.qa.internal;

/**
 * Sits between the model stream and the client: holds back the start of the answer while it
 * could still be the {@link PromptBuilder#NOT_COVERED} marker, so the marker is never
 * streamed. Once the text can no longer be the marker, it passes everything through.
 * <p>
 * Not thread-safe: one instance per answer, fed by one thread.
 */
final class NotCoveredFilter {

	private final StringBuilder held = new StringBuilder();

	private boolean passing;

	private boolean notCovered;

	/** Takes a piece of the model output and returns the text to stream now, possibly empty. */
	String accept(String piece) {
		if (notCovered) {
			return "";
		}
		if (passing) {
			return piece;
		}
		held.append(piece);
		String start = withoutLeadingDecoration(held);
		if (start.startsWith(PromptBuilder.NOT_COVERED)) {
			notCovered = true;
			held.setLength(0);
			return "";
		}
		if (PromptBuilder.NOT_COVERED.startsWith(start)) {
			return "";
		}
		return release();
	}

	/** Called when the model is done: returns any text still held back. */
	String finish() {
		return notCovered ? "" : release();
	}

	/** Whether the model answered with the marker. */
	boolean notCovered() {
		return notCovered;
	}

	private String release() {
		passing = true;
		String text = held.toString();
		held.setLength(0);
		return text;
	}

	/** Ignores whitespace and Markdown around the marker, such as {@code **NOT_COVERED**}. */
	private static String withoutLeadingDecoration(CharSequence text) {
		int i = 0;
		while (i < text.length() && (Character.isWhitespace(text.charAt(i)) || "*`\"'".indexOf(text.charAt(i)) >= 0)) {
			i++;
		}
		return text.subSequence(i, text.length()).toString();
	}

}
