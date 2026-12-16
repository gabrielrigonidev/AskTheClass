package com.asktheclass.ingestion.internal;

import java.util.UUID;

import com.asktheclass.ingestion.Segment;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
 * Entry point for segments that come from outside the simulator, such as a transcription
 * client. The first segment starts a lecture that has not started yet, with the
 * {@code EXTERNAL} feed; segments for a replayed lecture are rejected. The client finishes
 * the lecture.
 */
@RestController
@Tag(name = "Segments")
class SegmentController {

	private final LectureService lectures;

	private final SegmentIngestionService ingestion;

	SegmentController(LectureService lectures, SegmentIngestionService ingestion) {
		this.lectures = lectures;
		this.ingestion = ingestion;
	}

	@PostMapping("/lectures/{id}/segments")
	@Operation(summary = "Add a transcript segment", description = """
			Adds a timed piece of transcript to a lecture fed from outside the simulator. The first \
			segment starts the lecture, and each one moves the lecture clock to its `endMs`.""")
	@ApiResponse(responseCode = "204", description = "Stored")
	@ApiResponse(responseCode = "409", description = "Behind the lecture clock, or the lecture is replayed or finished")
	ResponseEntity<Void> add(@PathVariable UUID id, @Valid @RequestBody SegmentRequest request) {
		LectureId lectureId = LectureId.of(id);
		lectures.startIfCreated(lectureId, LectureFeed.EXTERNAL);
		ingestion.ingest(lectureId, LectureFeed.EXTERNAL,
				new Segment(request.startMs(), request.endMs(), request.text()));
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/lectures/{id}/finish")
	@Operation(summary = "Finish a lecture fed through segments", description = """
			Closes the open chunk and finishes the lecture, which triggers the summary of its last \
			block. A replayed lecture finishes on its own when its captions end.""")
	@ApiResponse(responseCode = "204", description = "Finished")
	@ApiResponse(responseCode = "409", description = "The lecture is not live, or is replayed")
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
