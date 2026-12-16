package com.asktheclass.transcription.internal;

import com.asktheclass.shared.InvalidInputException;

class InvalidAudioException extends InvalidInputException {

	InvalidAudioException(String message) {
		super(message);
	}

}
