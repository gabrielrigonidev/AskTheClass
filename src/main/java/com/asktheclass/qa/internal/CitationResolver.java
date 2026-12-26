package com.asktheclass.qa.internal;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.asktheclass.retrieval.RetrievedChunk;
import com.asktheclass.shared.Timestamps;
import com.asktheclass.shared.VideoLinks;

/**
 * Turns the span ids cited in an answer ({@code [C2]}, {@code [C1, C3]}) into lecture time
 * ranges. Ids that were not in the prompt are dropped, so a citation the model invents never
 * reaches the student.
 */
final class CitationResolver {

	private static final Pattern BRACKETS = Pattern.compile("\\[\\s*(C\\d+(?:\\s*[,;]\\s*C\\d+)*)\\s*]");

	private static final Pattern ID = Pattern.compile("C\\d+");

	List<Citation> resolve(String answer, Map<String, RetrievedChunk> spans, String sourceUrl) {
		Set<String> cited = new LinkedHashSet<>();
		Matcher brackets = BRACKETS.matcher(answer);
		while (brackets.find()) {
			Matcher ids = ID.matcher(brackets.group(1));
			while (ids.find()) {
				cited.add(ids.group());
			}
		}
		List<Citation> citations = new ArrayList<>();
		for (String id : cited) {
			RetrievedChunk span = spans.get(id);
			if (span != null) {
				citations.add(new Citation(id, span.source(), span.chunkId(), span.startMs(), span.endMs(),
						Timestamps.format(span.startMs()), VideoLinks.at(sourceUrl, span.startMs()), span.text()));
			}
		}
		return citations;
	}

}
