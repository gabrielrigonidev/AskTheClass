package com.asktheclass.suggestion;

import java.util.UUID;

import com.asktheclass.shared.NotFoundException;

class SuggestionNotFoundException extends NotFoundException {

	SuggestionNotFoundException(UUID id) {
		super("Suggestion " + id + " does not exist");
	}

}
