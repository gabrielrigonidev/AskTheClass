package com.asktheclass.lecture;

import com.asktheclass.shared.ConflictException;

/**
 * The operation does not fit the lecture's status or clock, such as starting a lecture
 * twice or moving its clock backwards.
 */
public class LectureStateException extends ConflictException {

	LectureStateException(String message) {
		super(message);
	}

}
