package com.asktheclass.transcription.internal;

import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;

/** The transcription model failed; the client may send the same piece again. */
class TranscriptionFailedException extends ErrorResponseException {

	TranscriptionFailedException(Throwable cause) {
		super(HttpStatus.BAD_GATEWAY, cause);
		setDetail("The transcription model did not answer; send the piece again");
	}

}
