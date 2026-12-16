package com.asktheclass.qa.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class NotCoveredFilterTest {

	@Test
	void neverStreamsTheMarker() {
		NotCoveredFilter filter = new NotCoveredFilter();

		String streamed = feed(filter, "NOT", "_COV", "ERED");

		assertThat(streamed).isEmpty();
		assertThat(filter.notCovered()).isTrue();
	}

	@Test
	void recognisesTheMarkerInMarkdown() {
		NotCoveredFilter filter = new NotCoveredFilter();

		assertThat(feed(filter, " **NOT_COVERED**")).isEmpty();
		assertThat(filter.notCovered()).isTrue();
	}

	@Test
	void releasesTheHeldStartOnceItCannotBeTheMarker() {
		NotCoveredFilter filter = new NotCoveredFilter();

		assertThat(filter.accept("NO")).isEmpty();
		assertThat(filter.accept("T a marker")).isEqualTo("NOT a marker");
		assertThat(filter.accept(", just text")).isEqualTo(", just text");
		assertThat(filter.notCovered()).isFalse();
	}

	@Test
	void releasesAShortAnswerThatIsAPrefixOfTheMarker() {
		NotCoveredFilter filter = new NotCoveredFilter();

		assertThat(filter.accept("NO")).isEmpty();
		assertThat(filter.finish()).isEqualTo("NO");
		assertThat(filter.notCovered()).isFalse();
	}

	@Test
	void passesAnAnswerThroughAsItArrives() {
		NotCoveredFilter filter = new NotCoveredFilter();

		assertThat(filter.accept("Embeddings ")).isEqualTo("Embeddings ");
		assertThat(filter.accept("are vectors [C1].")).isEqualTo("are vectors [C1].");
	}

	private static String feed(NotCoveredFilter filter, String... pieces) {
		StringBuilder streamed = new StringBuilder();
		for (String piece : List.of(pieces)) {
			streamed.append(filter.accept(piece));
		}
		return streamed.append(filter.finish()).toString();
	}

}
