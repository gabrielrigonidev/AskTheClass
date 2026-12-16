package com.asktheclass.transcription.internal;

import com.asktheclass.shared.ConflictException;

/** The lecture would not take the piece; raised before the piece is transcribed. */
class PieceRejectedException extends ConflictException {

	PieceRejectedException(String message) {
		super(message);
	}

}
