package com.asktheclass.qa.internal;

import java.util.UUID;

import com.asktheclass.shared.NotFoundException;

class QuestionNotFoundException extends NotFoundException {

	QuestionNotFoundException(UUID id) {
		super("Question " + id + " does not exist");
	}

}
