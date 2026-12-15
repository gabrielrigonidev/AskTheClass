package com.asktheclass.shared;

/**
 * Base class for "the requested thing does not exist"; the API answers 404.
 */
public abstract class NotFoundException extends RuntimeException {

	protected NotFoundException(String message) {
		super(message);
	}

}
