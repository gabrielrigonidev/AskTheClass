package com.asktheclass.suggestion;

import java.util.List;
import java.util.UUID;

import com.asktheclass.lecture.Lecture;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.suggestion.internal.SuggestionRepository;
import org.springframework.stereotype.Service;

/**
 * Public API of the suggestion module: the questions suggested so far and the student's
 * feedback on them.
 */
@Service
public class SuggestionService {

	private final LectureService lectures;

	private final SuggestionRepository suggestions;

	SuggestionService(LectureService lectures, SuggestionRepository suggestions) {
		this.lectures = lectures;
		this.suggestions = suggestions;
	}

	/** The suggestions of a lecture, oldest first. Fails if the lecture does not exist. */
	public List<SuggestedQuestion> list(LectureId lectureId) {
		Lecture lecture = lectures.get(lectureId);
		return suggestions.findByLecture(lectureId, lecture.sourceUrl());
	}

	/** Records the student's verdict, replacing an earlier one. Fails if the suggestion does not exist. */
	public void giveFeedback(UUID suggestionId, SuggestionFeedback feedback) {
		if (!suggestions.setFeedback(suggestionId, feedback)) {
			throw new SuggestionNotFoundException(suggestionId);
		}
	}

}
