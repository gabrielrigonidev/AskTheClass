package com.asktheclass.ingestion.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SentenceSplitterTest {

	@Test
	void returnsSentencesWithoutSurroundingWhitespace() {
		String text = "  First one. Second one?  And an unfinished third";

		assertThat(new SentenceSplitter().split(text))
			.extracting(span -> text.substring(span.begin(), span.end()))
			.containsExactly("First one.", "Second one?", "And an unfinished third");
	}

}
