package com.asktheclass.ingestion.internal;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Splits English text into sentences with the JDK's {@link BreakIterator}.
 */
class SentenceSplitter {

	/**
	 * A sentence as character offsets into the text, without surrounding whitespace.
	 */
	record Span(int begin, int end) {
	}

	List<Span> split(String text) {
		BreakIterator iterator = BreakIterator.getSentenceInstance(Locale.ENGLISH);
		iterator.setText(text);
		List<Span> spans = new ArrayList<>();
		for (int start = iterator.first(), end = iterator.next(); end != BreakIterator.DONE; start = end, end = iterator
			.next()) {
			int begin = start;
			int finish = end;
			while (begin < finish && Character.isWhitespace(text.charAt(begin))) {
				begin++;
			}
			while (finish > begin && Character.isWhitespace(text.charAt(finish - 1))) {
				finish--;
			}
			if (begin < finish) {
				spans.add(new Span(begin, finish));
			}
		}
		return spans;
	}

}
