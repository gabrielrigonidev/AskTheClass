package com.asktheclass.transcription.internal;

import com.asktheclass.shared.AskTheClassProperties;
import com.openai.models.audio.AudioResponseFormat;
import org.springframework.ai.audio.transcription.AudioTranscription;
import org.springframework.ai.audio.transcription.AudioTranscriptionPrompt;
import org.springframework.ai.audio.transcription.AudioTranscriptionResponse;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.openai.OpenAiAudioTranscriptionOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Sends one audio piece, Ogg Opus or WAV, to the transcription model.
 * <p>
 * The model is set on every request: Spring AI replaces the configured model with its own
 * default when request options leave it out.
 */
@Component
class PieceTranscriber {

	private final ObjectProvider<TranscriptionModel> model;

	private final AskTheClassProperties.Transcription settings;

	PieceTranscriber(ObjectProvider<TranscriptionModel> model, AskTheClassProperties properties) {
		this.model = model;
		this.settings = properties.transcription();
	}

	/**
	 * The text of the piece, stripped; empty when it has no speech.
	 * @param prompt glossary and previous text that guide the spelling, or null
	 */
	String transcribe(AudioPiece piece, String prompt) {
		TranscriptionModel transcription = model.getIfAvailable();
		if (transcription == null) {
			throw new TranscriptionUnavailableException();
		}
		OpenAiAudioTranscriptionOptions.Builder options = OpenAiAudioTranscriptionOptions.builder();
		options.model(settings.model());
		options.language(settings.languageOrNull());
		options.prompt(prompt);
		options.responseFormat(AudioResponseFormat.TEXT);
		AudioTranscriptionResponse response;
		try {
			response = transcription.call(new AudioTranscriptionPrompt(resource(piece), options.build()));
		}
		catch (RuntimeException ex) {
			throw new TranscriptionFailedException(ex);
		}
		AudioTranscription result = (response != null) ? response.getResult() : null;
		String text = (result != null) ? result.getOutput() : null;
		return (text != null) ? text.strip() : "";
	}

	/** The API reads the audio format from the file name. */
	private static Resource resource(AudioPiece piece) {
		return new ByteArrayResource(piece.bytes()) {

			@Override
			public String getFilename() {
				return piece.fileName();
			}

		};
	}

}
