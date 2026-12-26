package com.asktheclass.suggestion.internal;

import java.util.ArrayList;
import java.util.List;

import com.asktheclass.ingestion.Segment;

/**
 * A numbered stretch of about 30 seconds of a window's transcript, which the model cites by id
 * ({@code S1}, {@code S2}, ...).
 */
record Span(String id, long startMs, long endMs, String text) {

	static final long LENGTH_MS = 30_000;

	/** Groups segments, in order, into spans; a segment longer than a span is a span of its own. */
	static List<Span> of(List<Segment> segments) {
		List<Span> spans = new ArrayList<>();
		StringBuilder text = new StringBuilder();
		long startMs = -1;
		long endMs = 0;
		for (Segment segment : segments) {
			if (startMs >= 0 && segment.endMs() - startMs > LENGTH_MS) {
				spans.add(new Span("S" + (spans.size() + 1), startMs, endMs, text.toString()));
				text.setLength(0);
				startMs = -1;
			}
			if (startMs < 0) {
				startMs = segment.startMs();
			}
			else {
				text.append(' ');
			}
			text.append(segment.text());
			endMs = segment.endMs();
		}
		if (startMs >= 0) {
			spans.add(new Span("S" + (spans.size() + 1), startMs, endMs, text.toString()));
		}
		return spans;
	}

}
