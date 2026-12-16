package com.asktheclass.ingestion.internal;

import java.util.List;
import java.util.UUID;

import com.asktheclass.ingestion.Segment;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.Timestamps;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Transcript")
class TranscriptController {

	/** Segments per response; a reader asks again from the last one it got. */
	static final int PAGE = 500;

	private final LectureService lectures;

	private final SegmentIngestionService ingestion;

	TranscriptController(LectureService lectures, SegmentIngestionService ingestion) {
		this.lectures = lectures;
		this.ingestion = ingestion;
	}

	@GetMapping("/lectures/{id}/transcript")
	@Operation(summary = "Read what was said so far", description = """
			The lecture's transcript, in order, as segments with their times: caption cues for a \
			replayed lecture, transcribed pieces for live audio. Returns up to 500 segments that ended \
			after `afterMs`; to follow a lecture, ask again with the `endMs` of the last segment.""")
	TranscriptResponse transcript(@PathVariable UUID id,
			@Parameter(description = "Only segments that ended after this time, in milliseconds")
			@RequestParam(defaultValue = "0") @PositiveOrZero long afterMs) {
		LectureId lectureId = LectureId.of(id);
		lectures.get(lectureId);
		List<Line> lines = ingestion.segmentsAfter(lectureId, afterMs, PAGE).stream().map(Line::of).toList();
		return new TranscriptResponse(lines, lines.size() == PAGE);
	}

	/**
	 * @param more whether more segments follow the last one returned
	 */
	record TranscriptResponse(List<Line> segments, boolean more) {
	}

	/**
	 * @param timestamp {@code startMs} formatted as {@code hh:mm:ss}
	 */
	record Line(long startMs, long endMs, String timestamp, String text) {

		static Line of(Segment segment) {
			return new Line(segment.startMs(), segment.endMs(), Timestamps.format(segment.startMs()), segment.text());
		}

	}

}
