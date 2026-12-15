package com.asktheclass.simulator.internal;

import com.asktheclass.shared.InvalidInputException;

class VttParseException extends InvalidInputException {

	VttParseException(String message) {
		super(message);
	}

	static VttParseException atLine(int line, String message) {
		return new VttParseException("Invalid WebVTT at line " + line + ": " + message);
	}

}
