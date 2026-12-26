package com.asktheclass.suggestion.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.asktheclass.ingestion.Segment;
import org.junit.jupiter.api.Test;

class SpanTest {

	@Test
	void groupsSegmentsIntoNumberedSpansOfAboutThirtySeconds() {
		List<Span> spans = Span.of(List.of(new Segment(0, 10_000, "One."), new Segment(10_000, 25_000, "Two."),
				new Segment(25_000, 40_000, "Three."), new Segment(40_000, 100_000, "A long one."),
				new Segment(100_000, 104_000, "Last.")));

		assertThat(spans).containsExactly(new Span("S1", 0, 25_000, "One. Two."),
				new Span("S2", 25_000, 40_000, "Three."), new Span("S3", 40_000, 100_000, "A long one."),
				new Span("S4", 100_000, 104_000, "Last."));
	}

	@Test
	void hasNoSpansWithoutSpeech() {
		assertThat(Span.of(List.of())).isEmpty();
	}

}
