package com.asktheclass.shared;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TokenCounterTest {

	private final TokenCounter tokens = new TokenCounter();

	@Test
	void countsSpecialTokensAsOrdinaryText() {
		String before = "GPT-2 marks the end of a text with";

		assertThat(tokens.count(before + " <|endoftext|>")).isGreaterThan(tokens.count(before));
	}

}
