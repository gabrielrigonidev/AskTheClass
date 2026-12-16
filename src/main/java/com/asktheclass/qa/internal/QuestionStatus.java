package com.asktheclass.qa.internal;

/**
 * Where the answer to a question stands.
 */
enum QuestionStatus {

	/** Registered; the answer is being generated. */
	PENDING,

	/** Answered from the lecture, with citations. */
	ANSWERED,

	/** The lecture has not covered the subject yet: no candidate, or the model said so. */
	NOT_COVERED,

	/** The answer could not be generated (model or infrastructure error, or a restart). */
	FAILED;

	boolean isFinal() {
		return this != PENDING;
	}

}
