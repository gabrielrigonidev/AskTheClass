package com.asktheclass.ingestion.internal;

import java.util.UUID;

import com.asktheclass.ingestion.Segment;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Entry point for segments that come from outside the simulator (real audio in V3). The
 * first segment starts a lecture that has not started yet, with the {@code EXTERNAL} feed;
 * segments for a replayed lecture are rejected. The client finishes the lecture.
 */
@RestController
class SegmentController {

	private final LectureService lectures;

	private final SegmentIngestionService ingestion;

	SegmentController(LectureService lectures, SegmentIngestionService ingestion) {
		this.lectures = lectures;
		this.ingestion = ingestion;
	}

	@PostMapping("/lectures/{id}/segments")
	ResponseEntity<Void> add(@PathVariable UUID id, @Valid @RequestBody SegmentRequest request) {
		LectureId lectureId = LectureId.of(id);
		lectures.startIfCreated(lectureId, LectureFeed.EXTERNAL);
		ingestion.ingest(lectureId, LectureFeed.EXTERNAL,
				new Segment(request.startMs(), request.endMs(), request.text()));
		return ResponseEntity.noContent().build();
	}

	/**
	 * Ends a lecture fed through this API: closes its open chunk and finishes it. A replayed
	 * lecture finishes on its own when its caption file ends.
	 */
	@PostMapping("/lectures/{id}/finish")
	ResponseEntity<Void> finish(@PathVariable UUID id) {
		ingestion.finish(LectureId.of(id), LectureFeed.EXTERNAL);
		return ResponseEntity.noContent().build();
	}

	record SegmentRequest(@NotNull @PositiveOrZero Long startMs, @NotNull @PositiveOrZero Long endMs,
			@NotBlank @Size(max = 5000) String text) {

		@AssertTrue(message = "endMs must not be before startMs")
		public boolean isOrdered() {
			return startMs == null || endMs == null || endMs >= startMs;
		}

	}

}
