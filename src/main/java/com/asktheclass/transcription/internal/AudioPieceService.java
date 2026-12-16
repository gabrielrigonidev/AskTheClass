package com.asktheclass.transcription.internal;

import com.asktheclass.ingestion.Segment;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.ingestion.TranscriptExcerpt;
import com.asktheclass.lecture.Lecture;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.lecture.LectureStatus;
import com.asktheclass.shared.AskTheClassProperties;
import com.asktheclass.shared.LectureId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Turns a piece of live audio into a segment of the lecture: checks that the lecture takes
 * it, transcribes it with no transaction open, then ingests its text with the
 * {@code EXTERNAL} feed. The audio is not stored.
 */
@Service
class AudioPieceService {

	/** How far back the previous text is read from, for the transcription prompt. */
	private static final long PREVIOUS_TEXT_WINDOW_MS = 120_000;

	private static final Logger log = LoggerFactory.getLogger(AudioPieceService.class);

	private final LectureService lectures;

	private final SegmentIngestionService ingestion;

	private final PieceTranscriber transcriber;

	private final AskTheClassProperties.Transcription settings;

	AudioPieceService(LectureService lectures, SegmentIngestionService ingestion, PieceTranscriber transcriber,
			AskTheClassProperties properties) {
		this.lectures = lectures;
		this.ingestion = ingestion;
		this.transcriber = transcriber;
		this.settings = properties.transcription();
	}

	/**
	 * Transcribes a piece that starts {@code offsetMs} into the capture and adds its text to
	 * the lecture. A piece with no speech adds nothing and leaves the clock where it is.
	 */
	TranscribedPiece transcribe(LectureId lectureId, byte[] audio, long offsetMs) {
		AudioPiece piece = AudioPiece.of(audio);
		long durationMs = piece.durationMs();
		if (durationMs <= 0) {
			throw new InvalidAudioException("The piece has no audio");
		}
		if (durationMs > settings.maxPieceSeconds() * 1000L) {
			throw new InvalidAudioException("A piece lasts at most %d seconds; this one lasts %d ms"
				.formatted(settings.maxPieceSeconds(), durationMs));
		}
		long endMs = offsetMs + durationMs;
		Lecture lecture = lectures.get(lectureId);
		checkAccepts(lecture, offsetMs);

		String prompt = prompt(lecture, offsetMs);
		long started = System.nanoTime();
		String text = transcriber.transcribe(piece, prompt);
		long transcriptionMs = (System.nanoTime() - started) / 1_000_000;
		log.debug("Transcribed {} ms of lecture {} in {} ms", durationMs, lectureId, transcriptionMs);
		if (text.isEmpty()) {
			return new TranscribedPiece(offsetMs, endMs, "", transcriptionMs);
		}

		lectures.startIfCreated(lectureId, LectureFeed.EXTERNAL);
		ingestion.ingest(lectureId, LectureFeed.EXTERNAL, new Segment(offsetMs, endMs, text));
		return new TranscribedPiece(offsetMs, endMs, text, transcriptionMs);
	}

	/**
	 * Rejects a piece the lecture would not take before paying for its transcription. Pieces
	 * do not overlap, so a piece that starts before the clock was sent already: sent twice, its
	 * text would be stored twice. Ingestion checks the feed and the status again under the
	 * lecture lock.
	 */
	private static void checkAccepts(Lecture lecture, long offsetMs) {
		if (lecture.feed() == LectureFeed.REPLAY) {
			throw new PieceRejectedException("Lecture " + lecture.id() + " is replayed from its captions");
		}
		if (lecture.status() == LectureStatus.FINISHED) {
			throw new PieceRejectedException("Lecture " + lecture.id() + " has finished");
		}
		if (offsetMs < lecture.positionMs()) {
			throw new PieceRejectedException("The piece starts at %d ms, behind the lecture clock (%d ms)"
				.formatted(offsetMs, lecture.positionMs()));
		}
	}

	/** The glossary and the end of the text said before the piece, or null when there is neither. */
	private String prompt(Lecture lecture, long offsetMs) {
		StringBuilder prompt = new StringBuilder();
		if (!lecture.glossary().isEmpty()) {
			prompt.append("Glossary: ").append(String.join(", ", lecture.glossary())).append(". ");
		}
		if (settings.previousTextChars() > 0) {
			ingestion.textBetween(lecture.id(), Math.max(0, offsetMs - PREVIOUS_TEXT_WINDOW_MS), offsetMs)
				.map(TranscriptExcerpt::text)
				.map(text -> tail(text, settings.previousTextChars()))
				.ifPresent(previous -> prompt.append("Previously: ").append(previous));
		}
		String text = prompt.toString().strip();
		return text.isEmpty() ? null : text;
	}

	/** The last {@code chars} characters of {@code text}, starting at a word. */
	static String tail(String text, int chars) {
		String stripped = text.strip();
		if (stripped.length() <= chars) {
			return stripped;
		}
		int start = stripped.length() - chars;
		int space = stripped.indexOf(' ', start);
		return (space >= 0) ? stripped.substring(space + 1) : stripped.substring(start);
	}

}
