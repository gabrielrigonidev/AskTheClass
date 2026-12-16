package com.asktheclass.retrieval;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.asktheclass.shared.LectureId;
import org.junit.jupiter.api.Test;

class SearchRequestTest {

	@Test
	void rejectsRecentSpeechThatEndsAfterThePositionOfTheQuestion() {
		RecentSpeech fromTheFuture = new RecentSpeech(50_000, 61_000, "Said a second too late.");

		assertThatIllegalArgumentException()
			.isThrownBy(() -> new SearchRequest(LectureId.random(), "What was said?", 60_000, 5, fromTheFuture))
			.withMessageContaining("after the position of the question");
	}

	@Test
	void rejectsABlankQuestion() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new SearchRequest(LectureId.random(), "  ", 60_000, 5, null));
	}

}
