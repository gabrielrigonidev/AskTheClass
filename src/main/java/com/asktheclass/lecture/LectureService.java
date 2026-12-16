package com.asktheclass.lecture;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import com.asktheclass.lecture.internal.LectureRepository;
import com.asktheclass.shared.LectureId;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public API of the lecture module: lifecycle ({@code CREATED -> LIVE -> FINISHED}) and
 * the lecture clock.
 * <p>
 * A lecture starts with a {@link LectureFeed}, its only writer: moving the clock or
 * finishing the lecture from another feed is rejected.
 * <p>
 * The clock is the {@code position_ms} column itself. Every change reads the row with
 * {@code SELECT ... FOR UPDATE}, so writers of the same lecture are serialized until
 * their transaction commits.
 */
@Service
public class LectureService {

	private final LectureRepository lectures;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	LectureService(LectureRepository lectures, ApplicationEventPublisher events, Clock clock) {
		this.lectures = lectures;
		this.events = events;
		this.clock = clock;
	}

	@Transactional
	public Lecture create(String title, String sourceUrl) {
		return create(title, sourceUrl, null, List.of());
	}

	/**
	 * Creates a lecture that has not started yet. {@code topic} and {@code glossary} are
	 * optional: blank terms and repeats are dropped.
	 */
	@Transactional
	public Lecture create(String title, String sourceUrl, String topic, List<String> glossary) {
		Lecture lecture = Lecture.created(LectureId.random(), title, sourceUrl, topic, glossary, now());
		lectures.insert(lecture);
		return lecture;
	}

	@Transactional(readOnly = true)
	public Optional<Lecture> find(LectureId id) {
		return lectures.findById(id);
	}

	@Transactional(readOnly = true)
	public Lecture get(LectureId id) {
		return lectures.findById(id).orElseThrow(() -> new LectureNotFoundException(id));
	}

	/**
	 * Starts a lecture that has not started yet. {@code feed} becomes its only writer.
	 */
	@Transactional
	public Lecture start(LectureId id, LectureFeed feed) {
		Lecture lecture = lockForUpdate(id);
		if (lecture.status() != LectureStatus.CREATED) {
			throw new LectureStateException("Lecture " + id + " is " + lecture.status() + " and cannot start again");
		}
		return doStart(lecture, feed);
	}

	/**
	 * Starts the lecture if it has not started yet; does nothing if it is already live with
	 * the same feed.
	 */
	@Transactional
	public Lecture startIfCreated(LectureId id, LectureFeed feed) {
		Lecture lecture = lockForUpdate(id);
		if (lecture.status() == LectureStatus.CREATED) {
			return doStart(lecture, feed);
		}
		return requireLive(requireFeed(lecture, feed));
	}

	/**
	 * Locks the row of a live lecture until the caller's transaction ends, which serializes
	 * the caller with every other writer of the lecture.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Lecture lockLive(LectureId id, LectureFeed feed) {
		return requireLive(requireFeed(lockForUpdate(id), feed));
	}

	@Transactional
	public Lecture finish(LectureId id, LectureFeed feed) {
		Lecture lecture = requireLive(requireFeed(lockForUpdate(id), feed));
		Lecture finished = lecture.finished(now());
		lectures.update(finished);
		events.publishEvent(new LectureFinished(id, finished.positionMs()));
		return finished;
	}

	/**
	 * Moves the lecture clock forward. The lecture must be live and fed by {@code feed},
	 * and the clock never moves backwards.
	 */
	@Transactional
	public void advanceTo(LectureId id, LectureFeed feed, long positionMs) {
		Lecture lecture = requireLive(requireFeed(lockForUpdate(id), feed));
		if (positionMs < lecture.positionMs()) {
			throw new LectureStateException("Position " + positionMs + " ms is behind the lecture clock ("
					+ lecture.positionMs() + " ms) of lecture " + id);
		}
		lectures.update(lecture.advancedTo(positionMs));
	}

	@Transactional(readOnly = true)
	public long currentPositionMs(LectureId id) {
		return get(id).positionMs();
	}

	private Lecture doStart(Lecture lecture, LectureFeed feed) {
		Lecture started = lecture.started(feed, now());
		lectures.update(started);
		events.publishEvent(new LectureStarted(lecture.id()));
		return started;
	}

	private Lecture lockForUpdate(LectureId id) {
		return lectures.findByIdForUpdate(id).orElseThrow(() -> new LectureNotFoundException(id));
	}

	/**
	 * Checked before the status, so a writer from the wrong feed always gets the same answer.
	 */
	private static Lecture requireFeed(Lecture lecture, LectureFeed feed) {
		if (lecture.feed() != null && lecture.feed() != feed) {
			throw new LectureStateException(
					"Lecture " + lecture.id() + " is fed by " + lecture.feed() + ", not " + feed);
		}
		return lecture;
	}

	private static Lecture requireLive(Lecture lecture) {
		if (lecture.status() != LectureStatus.LIVE) {
			throw new LectureStateException("Lecture " + lecture.id() + " is " + lecture.status() + ", not LIVE");
		}
		return lecture;
	}

	private Instant now() {
		// Postgres keeps microseconds; truncating keeps snapshots equal to what is stored.
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

}
