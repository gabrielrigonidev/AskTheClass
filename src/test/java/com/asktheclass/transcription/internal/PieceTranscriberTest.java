package com.asktheclass.transcription.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.asktheclass.shared.AskTheClassProperties;
import org.junit.jupiter.api.Test;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;

class PieceTranscriberTest {

	@Test
	void withNoTranscriptionModelTheServiceIsUnavailable() {
		var noModel = new StaticListableBeanFactory().getBeanProvider(TranscriptionModel.class);
		var properties = new AskTheClassProperties(null, null, null, null, null, null,
				new AskTheClassProperties.Transcription("gpt-transcribe", "en", 200, 30));
		PieceTranscriber transcriber = new PieceTranscriber(noModel, properties);

		assertThatThrownBy(() -> transcriber.transcribe(AudioPiece.of(Wavs.silence(16_000, 1_000)), null))
			.isInstanceOfSatisfying(ErrorResponseException.class,
					ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
	}

	@Test
	void thePreviousTextStartsAtAWord() {
		assertThat(AudioPieceService.tail("short text", 200)).isEqualTo("short text");
		assertThat(AudioPieceService.tail("the cat sat on the mat", 9)).isEqualTo("the mat");
		assertThat(AudioPieceService.tail("unbroken", 4)).isEqualTo("oken");
	}

}
