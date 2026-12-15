package com.asktheclass.shared;

/**
 * Base class for "the request is valid but conflicts with the current state"; the API answers 409.
 */
public abstract class ConflictException extends RuntimeException {

	protected ConflictException(String message) {
		super(message);
	}

}
