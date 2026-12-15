package com.asktheclass.shared;

/**
 * Base class for input that cannot be processed, such as a malformed file; the API answers 400.
 */
public abstract class InvalidInputException extends RuntimeException {

	protected InvalidInputException(String message) {
		super(message);
	}

}
