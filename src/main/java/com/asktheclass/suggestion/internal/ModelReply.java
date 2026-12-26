package com.asktheclass.suggestion.internal;

import java.util.List;

/**
 * The JSON the model is asked to return; Spring AI sends its schema with the prompt and parses
 * the reply into it.
 *
 * @param questions at most the number the prompt allows, possibly none
 */
record ModelReply(List<Item> questions) {

	/**
	 * @param question the question, addressed to the lecturer
	 * @param kind {@code CLARIFY}, {@code DEEPER}, {@code EXAMPLE} or {@code CONNECT}
	 * @param span id of the span that prompted it, such as {@code S2}
	 */
	record Item(String question, String kind, String span) {
	}

}
