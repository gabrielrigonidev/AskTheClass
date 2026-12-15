package com.asktheclass.ingestion.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.asktheclass.ingestion.Segment;
import com.asktheclass.shared.TokenCounter;

/**
 * Turns the segments of one lecture into chunks. Not thread-safe: {@link Chunker} keeps one
 * per lecture and serializes access.
 * <p>
 * Segments are joined into sentences first, because captions often break mid-sentence. A
 * sentence spans from the earliest start of its segments to the end of the segment where
 * it ends. Segments arrive in order of their end time, and cues can overlap, so a later
 * segment may start earlier; a chunk likewise starts at the earliest start of its
 * sentences. Sentences then fill a chunk until the next one would take it past
 * {@code targetTokens}; the chunk closes and its last {@code overlapSentences} sentences
 * open the next one.
 * <p>
 * Text without sentence punctuation (some automatic captions) would never complete a
 * sentence, so an unfinished sentence longer than {@code targetTokens} is cut at the end of
 * the latest segment.
 */
class ChunkAssembler {

	private static final Pattern SENTENCE_END = Pattern.compile("[.!?][\"')\\]]*$");

	private final int targetTokens;

	private final int overlapSentences;

	private final TokenCounter tokens;

	private final SentenceSplitter splitter;

	/** Segments, or their unconsumed tails, not yet part of a complete sentence. */
	private final List<Segment> pending = new ArrayList<>();

	/** Sentences of the open chunk, starting with the overlap of the previous chunk. */
	private final List<Sentence> current = new ArrayList<>();

	private int currentTokens;

	/** Sentences in the open chunk that were not carried over as overlap. */
	private int freshSentences;

	ChunkAssembler(int targetTokens, int overlapSentences, TokenCounter tokens, SentenceSplitter splitter) {
		this.targetTokens = targetTokens;
		this.overlapSentences = overlapSentences;
		this.tokens = tokens;
		this.splitter = splitter;
	}

	List<ClosedChunk> accept(Segment segment) {
		pending.add(segment);
		List<ClosedChunk> closed = new ArrayList<>();
		for (Sentence sentence : drainSentences(false)) {
			add(sentence, closed);
		}
		return closed;
	}

	List<ClosedChunk> flush() {
		List<ClosedChunk> closed = new ArrayList<>();
		for (Sentence sentence : drainSentences(true)) {
			add(sentence, closed);
		}
		if (freshSentences > 0) {
			closed.add(close());
		}
		current.clear();
		currentTokens = 0;
		return closed;
	}

	private void add(Sentence sentence, List<ClosedChunk> closed) {
		if (freshSentences > 0 && currentTokens + sentence.tokens() > targetTokens) {
			closed.add(close());
		}
		current.add(sentence);
		currentTokens += sentence.tokens();
		freshSentences++;
	}

	private ClosedChunk close() {
		String text = current.stream().map(Sentence::text).collect(Collectors.joining(" "));
		long startMs = current.stream().mapToLong(Sentence::startMs).min().orElseThrow();
		ClosedChunk chunk = new ClosedChunk(startMs, current.getLast().endMs(), text, tokens.count(text));
		List<Sentence> overlap = List
			.copyOf(current.subList(Math.max(0, current.size() - overlapSentences), current.size()));
		current.clear();
		current.addAll(overlap);
		currentTokens = overlap.stream().mapToInt(Sentence::tokens).sum();
		freshSentences = 0;
		return chunk;
	}

	/**
	 * Removes the complete sentences from the pending text and returns them. With
	 * {@code all}, the unfinished last sentence is returned too.
	 */
	private List<Sentence> drainSentences(boolean all) {
		if (pending.isEmpty()) {
			return List.of();
		}
		String text = pending.stream().map(Segment::text).collect(Collectors.joining(" "));
		int[] offsets = segmentOffsets();
		List<SentenceSplitter.Span> spans = splitter.split(text);

		int complete = spans.size() - 1;
		String last = text.substring(spans.getLast().begin(), spans.getLast().end());
		if (all || SENTENCE_END.matcher(last).find() || tokens.count(last) > targetTokens) {
			complete = spans.size();
		}

		List<Sentence> sentences = new ArrayList<>(complete);
		for (int i = 0; i < complete; i++) {
			SentenceSplitter.Span span = spans.get(i);
			String sentence = text.substring(span.begin(), span.end());
			List<Segment> spoken = pending.subList(segmentAt(offsets, span.begin()),
					segmentAt(offsets, span.end() - 1) + 1);
			long startMs = spoken.stream().mapToLong(Segment::startMs).min().orElseThrow();
			sentences.add(new Sentence(sentence, startMs, spoken.getLast().endMs(), tokens.count(sentence)));
		}

		if (complete == spans.size()) {
			pending.clear();
		}
		else {
			keepFrom(spans.get(complete).begin(), text, offsets);
		}
		return sentences;
	}

	/** Start offset of each pending segment in the joined text (segments joined by one space). */
	private int[] segmentOffsets() {
		int[] offsets = new int[pending.size()];
		int offset = 0;
		for (int i = 0; i < pending.size(); i++) {
			offsets[i] = offset;
			offset += pending.get(i).text().length() + 1;
		}
		return offsets;
	}

	private static int segmentAt(int[] offsets, int position) {
		int index = 0;
		while (index + 1 < offsets.length && offsets[index + 1] <= position) {
			index++;
		}
		return index;
	}

	/** Keeps the pending text from {@code cut} on; a partly consumed segment keeps its times. */
	private void keepFrom(int cut, String text, int[] offsets) {
		int first = segmentAt(offsets, cut);
		List<Segment> kept = new ArrayList<>();
		Segment partial = pending.get(first);
		int partialEnd = offsets[first] + partial.text().length();
		kept.add(new Segment(partial.startMs(), partial.endMs(), text.substring(cut, partialEnd)));
		kept.addAll(pending.subList(first + 1, pending.size()));
		pending.clear();
		pending.addAll(kept);
	}

	private record Sentence(String text, long startMs, long endMs, int tokens) {
	}

}
