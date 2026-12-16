package com.asktheclass.transcription.internal;

import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;

/** No transcription model is configured, as with Ollama in the local profile. */
class TranscriptionUnavailableException extends ErrorResponseException {

	TranscriptionUnavailableException() {
		super(HttpStatus.SERVICE_UNAVAILABLE);
		setDetail("No transcription model is configured: live audio needs OpenAI");
	}

}
