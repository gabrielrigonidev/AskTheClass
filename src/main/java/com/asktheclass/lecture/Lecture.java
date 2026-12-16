package com.asktheclass.lecture;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.asktheclass.shared.LectureId;

/**
 * Snapshot of a lecture. {@code positionMs} is the lecture clock: how far into the
 * lecture the lecturer has spoken. {@code feed} is null until the lecture starts.
 * <p>
 * {@code topic} (what the lecture is about, or null) and {@code glossary} (its technical
 * terms, possibly empty) are optional context given when the lecture is created.
 */
public record Lecture(LectureId id, String title, String sourceUrl, LectureStatus status, LectureFeed feed,
		long positionMs, Instant createdAt, Instant startedAt, Instant finishedAt, String topic,
		List<String> glossary) {

	public Lecture {
		glossary = (glossary != null) ? List.copyOf(glossary) : List.of();
	}

	static Lecture created(LectureId id, String title, String sourceUrl, String topic, List<String> glossary,
			Instant now) {
		return new Lecture(id, title, sourceUrl, LectureStatus.CREATED, null, 0, now, null, null, normalize(topic),
				normalize(glossary));
	}

	Lecture started(LectureFeed newFeed, Instant now) {
		return new Lecture(id, title, sourceUrl, LectureStatus.LIVE, newFeed, 0, createdAt, now, null, topic,
				glossary);
	}

	Lecture finished(Instant now) {
		return new Lecture(id, title, sourceUrl, LectureStatus.FINISHED, feed, positionMs, createdAt, startedAt, now,
				topic, glossary);
	}

	Lecture advancedTo(long newPositionMs) {
		return new Lecture(id, title, sourceUrl, status, feed, newPositionMs, createdAt, startedAt, finishedAt, topic,
				glossary);
	}

	private static String normalize(String topic) {
		return (topic == null || topic.isBlank()) ? null : topic.strip();
	}

	/** Trimmed terms, without blanks or repeats, in the order given. */
	private static List<String> normalize(List<String> glossary) {
		if (glossary == null) {
			return List.of();
		}
		Set<String> terms = new LinkedHashSet<>();
		for (String term : glossary) {
			if (term != null && !term.isBlank()) {
				terms.add(term.strip());
			}
		}
		return List.copyOf(terms);
	}

}
