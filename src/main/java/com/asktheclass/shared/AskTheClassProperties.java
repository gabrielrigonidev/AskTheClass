package com.asktheclass.shared;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Application settings under the {@code asktheclass} prefix, validated at startup.
 */
@Validated
@ConfigurationProperties("asktheclass")
public record AskTheClassProperties(@Valid @NotNull Ai ai, @Valid @NotNull Chunking chunking,
		@Valid @NotNull Retrieval retrieval, @Valid @NotNull Summary summary, @Valid @NotNull Suggestions suggestions,
		@Valid @NotNull Simulator simulator, @Valid @NotNull Transcription transcription) {

	/**
	 * @param embeddingDimensions size of the embedding vectors; also the Flyway placeholder
	 * that sizes the {@code vector} column, so it must match the embedding model
	 */
	public record Ai(@Min(1) @Max(16000) int embeddingDimensions) {
	}

	/**
	 * @param targetTokens chunk size the chunker aims for; a chunk closes at the sentence
	 * end that would take it past this size
	 * @param overlapSentences sentences repeated at the start of the next chunk
	 */
	public record Chunking(@Min(20) int targetTokens, @PositiveOrZero int overlapSentences) {
	}

	/**
	 * @param topK candidates returned by a search
	 * @param maxDistance cosine distance above which a candidate is dropped (0 = same
	 * direction, 1 = unrelated)
	 * @param recentMaxTokens cap for the recent-speech candidate, keeping its newest part
	 */
	public record Retrieval(@Min(1) @Max(50) int topK,
			@DecimalMin("0.0") @DecimalMax("2.0") double maxDistance, @Min(20) int recentMaxTokens) {
	}

	/**
	 * @param blockMinutes length of the lecture blocks that get a summary each
	 */
	public record Summary(@Min(1) @Max(60) int blockMinutes) {

		public long blockMs() {
			return blockMinutes * 60_000L;
		}

	}

	/**
	 * @param enabled whether the lecture gets suggested questions at all
	 * @param windowMinutes length of the lecture windows that get one round of suggestions each
	 * @param maxPerRound most questions kept from one round
	 * @param duplicateDistance cosine distance below which a question counts as a repeat of one
	 * already suggested for the lecture, and is dropped
	 */
	public record Suggestions(boolean enabled, @Min(1) @Max(30) int windowMinutes, @Min(1) @Max(5) int maxPerRound,
			@DecimalMin("0.0") @DecimalMax("2.0") double duplicateDistance) {

		public long windowMs() {
			return windowMinutes * 60_000L;
		}

	}

	/**
	 * @param defaultSpeed replay speed when the request does not give one (1.0 = real time)
	 */
	public record Simulator(@DecimalMin("0.1") @DecimalMax("1000") double defaultSpeed) {
	}

	/**
	 * @param model transcription model, sent with every request
	 * @param language ISO-639-1 code of the lectures ({@code en}); blank lets the model detect it
	 * @param previousTextChars end of the previous piece's text sent in the transcription prompt,
	 * so a sentence cut by a pause and the spelling of terms carry over
	 * @param maxPieceSeconds longest piece of audio accepted in one request
	 */
	public record Transcription(@NotBlank String model, String language, @Min(0) @Max(1000) int previousTextChars,
			@Min(1) @Max(60) int maxPieceSeconds) {

		/** The language to send, or null to let the model detect it. */
		public String languageOrNull() {
			return (language == null || language.isBlank()) ? null : language.strip();
		}

	}

}
