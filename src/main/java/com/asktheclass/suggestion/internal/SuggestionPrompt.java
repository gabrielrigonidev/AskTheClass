package com.asktheclass.suggestion.internal;

import java.util.List;

import com.asktheclass.shared.Timestamps;
import com.asktheclass.summary.BlockSummary;

/**
 * The prompt of one round: rules in the system message, the window's numbered spans and some
 * context in the user message.
 */
final class SuggestionPrompt {

	private static final String SYSTEM = """
			You suggest questions that a student following a lecture live could ask the lecturer about what was just said.

			Rules:
			- Use only the numbered transcript spans. Every question must be about something a span says.
			- A lecture topic and a summary, when given, only help you read the spans: do not ask about them.
			- Prefer what the spans leave open: a term used without a definition, a skipped step, why or how something works, a request for an example, or a link to an idea said earlier.
			- Suggest at most %d questions. Suggest none when the spans are small talk, an ad, or off the subject of the lecture.
			- Never repeat or rephrase a question listed as already suggested.
			- Each question is one sentence of at most 25 words, addressed to the lecturer, in the language of the spans.
			- For each question, give the id of the one span that prompted it, such as S2, and its kind: CLARIFY (explain a term or claim), DEEPER (why or how), EXAMPLE (ask for an example) or CONNECT (relate it to something said earlier).
			""";

	private SuggestionPrompt() {
	}

	static String system(int maxQuestions) {
		return SYSTEM.formatted(maxQuestions);
	}

	/**
	 * @param topic the lecture topic, or null
	 * @param summary the latest block summary, or null
	 * @param earlier questions already suggested for the lecture, newest first
	 */
	static String user(String topic, BlockSummary summary, List<String> earlier, Windows.Window window,
			List<Span> spans) {
		StringBuilder user = new StringBuilder();
		if (topic != null) {
			user.append("Lecture topic: ").append(topic).append("\n\n");
		}
		if (summary != null) {
			user.append("Summary of the lecture up to ")
				.append(Timestamps.format(summary.endMs()))
				.append(":\n")
				.append(summary.summary())
				.append("\n\n");
		}
		if (!earlier.isEmpty()) {
			user.append("Questions already suggested:\n");
			earlier.forEach(question -> user.append("- ").append(question).append('\n'));
			user.append('\n');
		}
		user.append("Transcript from ")
			.append(Timestamps.format(window.startMs()))
			.append(" to ")
			.append(Timestamps.format(window.endMs()))
			.append(":\n");
		for (Span span : spans) {
			user.append('[')
				.append(span.id())
				.append("] ")
				.append(Timestamps.format(span.startMs()))
				.append(' ')
				.append(span.text())
				.append('\n');
		}
		return user.toString();
	}

}
