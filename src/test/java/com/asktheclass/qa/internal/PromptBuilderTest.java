package com.asktheclass.qa.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import com.asktheclass.retrieval.RetrievedChunk;
import com.asktheclass.retrieval.RetrievedChunk.Source;
import org.junit.jupiter.api.Test;

class PromptBuilderTest {

	private final PromptBuilder builder = new PromptBuilder();

	@Test
	void numbersTheSpansInOrderWithTheirTimeRanges() {
		RetrievedChunk stored = new RetrievedChunk(UUID.randomUUID(), Source.STORED, 62_000, 125_000,
				"Embeddings map words to vectors.", 0.31);
		RetrievedChunk recent = new RetrievedChunk(null, Source.RECENT, 3_600_000, 3_630_000,
				"  Attention weighs tokens.  ", 0.42);

		PromptBuilder.BuiltPrompt prompt = builder.build(" What is an embedding? ", List.of(stored, recent));

		assertThat(prompt.spans()).containsExactly(java.util.Map.entry("C1", stored), java.util.Map.entry("C2", recent));
		assertThat(prompt.user()).contains("[C1] 00:01:02 to 00:02:05:\nEmbeddings map words to vectors.")
			.contains("[C2] 01:00:00 to 01:00:30, just said:\nAttention weighs tokens.")
			.endsWith("Question: What is an embedding?");
	}

	@Test
	void tellsTheModelToUseOnlyTheSpansAndHowToSayTheyDoNotAnswer() {
		PromptBuilder.BuiltPrompt prompt = builder.build("Why?", List.of());

		assertThat(prompt.system()).contains("Use only the spans")
			.contains("[C1]")
			.contains("reply with exactly " + PromptBuilder.NOT_COVERED + " and nothing else")
			.contains("language of the question")
			.contains("no LaTeX");
	}

}
