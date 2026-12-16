package com.asktheclass.qa.internal;

import java.util.List;
import java.util.UUID;

import com.asktheclass.shared.LectureId;

/**
 * A student question and, once generated, its answer.
 *
 * @param askedAtMs lecture position when the question was registered: the answer only uses
 * what was said up to it
 */
record Question(UUID id, LectureId lectureId, String studentId, long askedAtMs, String text, QuestionStatus status,
		String answer, List<Citation> citations, Integer promptTokens, Integer completionTokens) {

	Question {
		citations = (citations != null) ? List.copyOf(citations) : List.of();
	}

	static Question pending(LectureId lectureId, String studentId, long askedAtMs, String text) {
		return new Question(UUID.randomUUID(), lectureId, studentId, askedAtMs, text, QuestionStatus.PENDING, null,
				List.of(), null, null);
	}

}
