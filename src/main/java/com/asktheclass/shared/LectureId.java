package com.asktheclass.shared;

import java.util.Objects;
import java.util.UUID;

/**
 * Identifier of a lecture, shared by every module that refers to one.
 */
public record LectureId(UUID value) {

	public LectureId {
		Objects.requireNonNull(value, "value must not be null");
	}

	public static LectureId random() {
		return new LectureId(UUID.randomUUID());
	}

	public static LectureId of(UUID value) {
		return new LectureId(value);
	}

	@Override
	public String toString() {
		return value.toString();
	}

}
