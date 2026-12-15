package com.asktheclass.ingestion.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.util.ArrayList;
import java.util.List;

import com.asktheclass.ingestion.Segment;
import com.asktheclass.shared.TokenCounter;
import org.junit.jupiter.api.Test;

class ChunkAssemblerTest {

	private static final TokenCounter TOKENS = new TokenCounter();

	private static ChunkAssembler assembler(int targetTokens, int overlapSentences) {
		return new ChunkAssembler(targetTokens, overlapSentences, TOKENS, new SentenceSplitter());
	}

	@Test
	void joinsSentencesBrokenAcrossSegments() {
		ChunkAssembler assembler = assembler(1000, 0);

		assertThat(assembler.accept(new Segment(0, 2000, "Good morning. Today we talk"))).isEmpty();
		assertThat(assembler.accept(new Segment(2000, 4000, "about vectors."))).isEmpty();

		assertThat(assembler.flush()).singleElement().satisfies(chunk -> {
			assertThat(chunk.text()).isEqualTo("Good morning. Today we talk about vectors.");
			assertThat(chunk.startMs()).isZero();
			assertThat(chunk.endMs()).isEqualTo(4000);
		});
	}

	@Test
	void sentenceSpansFromItsFirstSegmentStartToItsLastSegmentEnd() {
		// The longest sentence fills a chunk on its own, so every sentence gets its own chunk.
		// (A smaller target would also cut the unfinished "Today we talk" as unpunctuated text.)
		ChunkAssembler assembler = assembler(TOKENS.count("Today we talk about vectors."), 0);
		List<ClosedChunk> chunks = new ArrayList<>();

		chunks.addAll(assembler.accept(new Segment(0, 2000, "Good morning. Today we talk")));
		chunks.addAll(assembler.accept(new Segment(2000, 4000, "about vectors.")));
		chunks.addAll(assembler.accept(new Segment(4000, 6000, "Next topic.")));
		chunks.addAll(assembler.flush());

		assertThat(chunks).extracting(ClosedChunk::startMs, ClosedChunk::endMs, ClosedChunk::text)
			.containsExactly(tuple(0L, 2000L, "Good morning."),
					tuple(0L, 4000L, "Today we talk about vectors."),
					tuple(4000L, 6000L, "Next topic."));
	}

	@Test
	void sentenceStartsAtTheEarliestStartOfItsSegments() {
		// Cues can overlap: the cue delivered second (it ends later) started first.
		ChunkAssembler assembler = assembler(TOKENS.count("Gamma three."), 0);
		List<ClosedChunk> chunks = new ArrayList<>();

		chunks.addAll(assembler.accept(new Segment(1000, 3000, "Beta two. Gamma")));
		chunks.addAll(assembler.accept(new Segment(0, 5000, "three.")));
		chunks.addAll(assembler.flush());

		assertThat(chunks).extracting(ClosedChunk::startMs, ClosedChunk::endMs, ClosedChunk::text)
			.containsExactly(tuple(1000L, 3000L, "Beta two."), tuple(0L, 5000L, "Gamma three."));
	}

	@Test
	void chunkStartsAtTheEarliestStartOfItsSentences() {
		ChunkAssembler assembler = assembler(1000, 0);

		assertThat(assembler.accept(new Segment(1000, 3000, "Beta two."))).isEmpty();
		assertThat(assembler.accept(new Segment(0, 5000, "Alpha one."))).isEmpty();

		assertThat(assembler.flush()).singleElement().satisfies(chunk -> {
			assertThat(chunk.text()).isEqualTo("Beta two. Alpha one.");
			assertThat(chunk.startMs()).isZero();
			assertThat(chunk.endMs()).isEqualTo(5000);
		});
	}

	@Test
	void closesBeforeExceedingTheTargetAndRepeatsTheLastSentence() {
		String first = "Embeddings map words to vectors.";
		String second = "Similar words get similar vectors.";
		String third = "Cosine similarity compares them.";
		ChunkAssembler assembler = assembler(TOKENS.count(first) + TOKENS.count(second), 1);

		assertThat(assembler.accept(new Segment(0, 3000, first))).isEmpty();
		assertThat(assembler.accept(new Segment(3000, 6000, second))).isEmpty();
		List<ClosedChunk> closed = assembler.accept(new Segment(6000, 9000, third));
		List<ClosedChunk> rest = assembler.flush();

		assertThat(closed).singleElement().satisfies(chunk -> {
			assertThat(chunk.text()).isEqualTo(first + " " + second);
			assertThat(chunk.startMs()).isZero();
			assertThat(chunk.endMs()).isEqualTo(6000);
			assertThat(chunk.tokenCount()).isEqualTo(TOKENS.count(chunk.text()));
		});
		assertThat(rest).singleElement().satisfies(chunk -> {
			assertThat(chunk.text()).isEqualTo(second + " " + third);
			assertThat(chunk.startMs()).isEqualTo(3000);
			assertThat(chunk.endMs()).isEqualTo(9000);
		});
	}

	@Test
	void flushEmitsTheUnfinishedSentenceOnce() {
		ChunkAssembler assembler = assembler(1000, 1);

		assertThat(assembler.accept(new Segment(0, 3000, "We stop here without a period"))).isEmpty();

		assertThat(assembler.flush()).extracting(ClosedChunk::text).containsExactly("We stop here without a period");
		assertThat(assembler.flush()).isEmpty();
	}

	@Test
	void cutsUnpunctuatedTextOnceItExceedsTheTarget() {
		// "word" repeated: ten tokens per segment, and no sentence punctuation at all.
		String tenWords = "word ".repeat(10).strip();
		ChunkAssembler assembler = assembler(25, 0);
		List<ClosedChunk> chunks = new ArrayList<>();

		for (int i = 0; i < 6; i++) {
			chunks.addAll(assembler.accept(new Segment(i * 1000L, i * 1000L + 1000, tenWords)));
		}
		List<ClosedChunk> rest = assembler.flush();

		assertThat(chunks).singleElement().satisfies(chunk -> {
			assertThat(chunk.startMs()).isZero();
			assertThat(chunk.endMs()).isEqualTo(3000);
			assertThat(chunk.text().split(" ")).hasSize(30);
		});
		assertThat(rest).singleElement().satisfies(chunk -> {
			assertThat(chunk.startMs()).isEqualTo(3000);
			assertThat(chunk.endMs()).isEqualTo(6000);
		});
	}

}
