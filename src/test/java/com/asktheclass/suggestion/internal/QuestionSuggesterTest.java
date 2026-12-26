package com.asktheclass.suggestion.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import com.asktheclass.suggestion.SuggestionKind;
import org.junit.jupiter.api.Test;

class QuestionSuggesterTest {

	private static final List<Span> SPANS = List.of(new Span("S1", 0, 30_000, "a"),
			new Span("S2", 30_000, 60_000, "b"));

	@Test
	void keepsQuestionsThatCiteASpanOfThePrompt() {
		List<QuestionSuggester.Candidate> kept = QuestionSuggester.keep(reply(
				new ModelReply.Item("  Why   does it work? ", "deeper", "S2"),
				new ModelReply.Item("What is it?", "clarify", "[s1]")), SPANS, 2);

		assertThat(kept).containsExactly(new QuestionSuggester.Candidate(SuggestionKind.DEEPER, "Why does it work?",
				SPANS.get(1)), new QuestionSuggester.Candidate(SuggestionKind.CLARIFY, "What is it?", SPANS.get(0)));
	}

	@Test
	void dropsInventedSpansAndQuestionsThatAreEmptyOrTooLong() {
		List<QuestionSuggester.Candidate> kept = QuestionSuggester.keep(reply(
				new ModelReply.Item("Cites a span that was not there?", "DEEPER", "S3"),
				new ModelReply.Item("Cites no span?", "DEEPER", "the second one"),
				new ModelReply.Item(" ", "DEEPER", "S1"), new ModelReply.Item("x".repeat(301), "DEEPER", "S1"),
				new ModelReply.Item(null, "DEEPER", "S1"), null), SPANS, 2);

		assertThat(kept).isEmpty();
	}

	@Test
	void keepsAtMostTheAllowedNumberAndReadsAnUnknownKindAsDeeper() {
		List<QuestionSuggester.Candidate> kept = QuestionSuggester.keep(reply(new ModelReply.Item("One?", "odd", "1"),
				new ModelReply.Item("Two?", "EXAMPLE", "S2"), new ModelReply.Item("Three?", "EXAMPLE", "S2")), SPANS, 2);

		assertThat(kept).extracting(QuestionSuggester.Candidate::text).containsExactly("One?", "Two?");
		assertThat(kept.getFirst().kind()).isEqualTo(SuggestionKind.DEEPER);
		assertThat(QuestionSuggester.keep(null, SPANS, 2)).isEmpty();
		assertThat(QuestionSuggester.keep(new ModelReply(null), SPANS, 2)).isEmpty();
	}

	private static ModelReply reply(ModelReply.Item... items) {
		return new ModelReply(Arrays.asList(items));
	}

}
