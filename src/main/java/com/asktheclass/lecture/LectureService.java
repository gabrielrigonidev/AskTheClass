package com.asktheclass.lecture;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
		Lecture lecture = Lecture.created(LectureId.random(), title, sourceUrl, now());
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

	@Transactional
	public Lecture start(LectureId id) {
		Lecture lecture = lockForUpdate(id);
		if (lecture.status() != LectureStatus.CREATED) {
			throw new LectureStateException("Lecture " + id + " is " + lecture.status() + " and cannot start again");
		}
		return doStart(lecture);
	}

	/**
	 * Starts the lecture if it has not started yet; does nothing if it is already live.
	 */
	@Transactional
	public Lecture startIfCreated(LectureId id) {
		Lecture lecture = lockForUpdate(id);
		return switch (lecture.status()) {
			case CREATED -> doStart(lecture);
			case LIVE -> lecture;
			case FINISHED -> throw new LectureStateException("Lecture " + id + " has already finished");
		};
	}

	/**
	 * Locks the row of a live lecture until the caller's transaction ends, which serializes
	 * the caller with every other writer of the lecture.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Lecture lockLive(LectureId id) {
		return requireLive(lockForUpdate(id));
	}

	@Transactional
	public Lecture finish(LectureId id) {
		Lecture lecture = requireLive(lockForUpdate(id));
		Lecture finished = lecture.finished(now());
		lectures.update(finished);
		events.publishEvent(new LectureFinished(id, finished.positionMs()));
		return finished;
	}

	/**
	 * Moves the lecture clock forward. The lecture must be live and the clock never
	 * moves backwards.
	 */
	@Transactional
	public void advanceTo(LectureId id, long positionMs) {
		Lecture lecture = requireLive(lockForUpdate(id));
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

	private Lecture doStart(Lecture lecture) {
		Lecture started = lecture.started(now());
		lectures.update(started);
		events.publishEvent(new LectureStarted(lecture.id()));
		return started;
	}

	private Lecture lockForUpdate(LectureId id) {
		return lectures.findByIdForUpdate(id).orElseThrow(() -> new LectureNotFoundException(id));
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
