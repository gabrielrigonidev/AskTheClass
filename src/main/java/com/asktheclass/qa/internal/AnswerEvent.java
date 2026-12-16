package com.asktheclass.qa.internal;

import java.util.List;

/**
 * Events of an answer stream, sent to the client as server-sent events.
 */
sealed interface AnswerEvent {

	/** SSE event name. */
	String name();

	/** A piece of the answer text, as the model generates it. */
	record Token(String text) implements AnswerEvent {

		@Override
		public String name() {
			return "token";
		}

	}

	/** The spans the answer cites, sent once the answer is complete. */
	record Citations(List<Citation> citations) implements AnswerEvent {

		@Override
		public String name() {
			return "citations";
		}

	}

	/** Closes the stream with the final status and the token counts of the model call. */
	record Done(QuestionStatus status, Integer promptTokens, Integer completionTokens) implements AnswerEvent {

		@Override
		public String name() {
			return "done";
		}

	}

}
