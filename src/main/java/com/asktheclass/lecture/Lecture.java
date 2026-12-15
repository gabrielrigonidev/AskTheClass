package com.asktheclass.lecture;

import java.time.Instant;

import com.asktheclass.shared.LectureId;

/**
 * Snapshot of a lecture. {@code positionMs} is the lecture clock: how far into the
 * lecture the lecturer has spoken. {@code feed} is null until the lecture starts.
 */
public record Lecture(LectureId id, String title, String sourceUrl, LectureStatus status, LectureFeed feed,
		long positionMs, Instant createdAt, Instant startedAt, Instant finishedAt) {

	static Lecture created(LectureId id, String title, String sourceUrl, Instant now) {
		return new Lecture(id, title, sourceUrl, LectureStatus.CREATED, null, 0, now, null, null);
	}

	Lecture started(LectureFeed newFeed, Instant now) {
		return new Lecture(id, title, sourceUrl, LectureStatus.LIVE, newFeed, 0, createdAt, now, null);
	}

	Lecture finished(Instant now) {
		return new Lecture(id, title, sourceUrl, LectureStatus.FINISHED, feed, positionMs, createdAt, startedAt, now);
	}

	Lecture advancedTo(long newPositionMs) {
		return new Lecture(id, title, sourceUrl, status, feed, newPositionMs, createdAt, startedAt, finishedAt);
	}

}
