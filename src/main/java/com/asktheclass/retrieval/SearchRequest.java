package com.asktheclass.retrieval;

import java.util.Objects;

import com.asktheclass.shared.LectureId;

/**
 * A search over what a lecture has said up to {@code upToMs}.
 *
 * @param upToMs the lecture position the question was asked at; nothing said after it can
 * be returned
 * @param k how many candidates to return at most
 * @param recentSpeech optional; must have ended by {@code upToMs}
 */
public record SearchRequest(LectureId lectureId, String question, long upToMs, int k, RecentSpeech recentSpeech) {

	public SearchRequest {
		Objects.requireNonNull(lectureId, "lectureId must not be null");
		Objects.requireNonNull(question, "question must not be null");
		if (question.isBlank()) {
			throw new IllegalArgumentException("question must not be blank");
		}
		if (k < 1) {
			throw new IllegalArgumentException("k must be at least 1: " + k);
		}
		if (recentSpeech != null && recentSpeech.endMs() > upToMs) {
			throw new IllegalArgumentException("Recent speech ends at " + recentSpeech.endMs()
					+ " ms, after the position of the question (" + upToMs + " ms)");
		}
	}

}
