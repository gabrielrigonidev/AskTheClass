package com.asktheclass.lecture;

import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.NotFoundException;

public class LectureNotFoundException extends NotFoundException {

	LectureNotFoundException(LectureId id) {
		super("Lecture " + id + " does not exist");
	}

}
