package com.asktheclass.shared;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Application settings under the {@code asktheclass} prefix, validated at startup.
 */
@Validated
@ConfigurationProperties("asktheclass")
public record AskTheClassProperties(@Valid @NotNull Chunking chunking, @Valid @NotNull Simulator simulator) {

	/**
	 * @param targetTokens chunk size the chunker aims for; a chunk closes at the sentence
	 * end that would take it past this size
	 * @param overlapSentences sentences repeated at the start of the next chunk
	 */
	public record Chunking(@Min(20) int targetTokens, @PositiveOrZero int overlapSentences) {
	}

	/**
	 * @param defaultSpeed replay speed when the request does not give one (1.0 = real time)
	 */
	public record Simulator(@DecimalMin("0.1") @DecimalMax("1000") double defaultSpeed) {
	}

}
