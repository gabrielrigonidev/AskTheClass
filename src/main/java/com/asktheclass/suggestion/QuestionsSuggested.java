package com.asktheclass.suggestion;

import java.util.List;

import com.asktheclass.shared.LectureId;

/**
 * Published when a round of suggestions stores at least one question.
 */
public record QuestionsSuggested(LectureId lectureId, List<SuggestedQuestion> questions) {

	public QuestionsSuggested {
		questions = List.copyOf(questions);
	}

}
