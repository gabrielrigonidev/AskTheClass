package com.asktheclass.suggestion;

import java.util.UUID;

/**
 * A question a student could ask the lecturer, suggested from what was just said.
 *
 * @param startMs start of the transcript span that prompted the question
 * @param endMs end of that span
 * @param timestamp {@code startMs} formatted as {@code hh:mm:ss}
 * @param quote what was said in that span
 * @param link the lecture's video at {@code startMs}, or null when the lecture has no source URL
 * @param feedback the student's verdict, or null before they give one
 */
public record SuggestedQuestion(UUID id, SuggestionKind kind, String text, long startMs, long endMs,
		String timestamp, String quote, String link, SuggestionFeedback feedback) {
}
