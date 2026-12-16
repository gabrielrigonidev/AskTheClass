package com.asktheclass.lecture.internal;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.asktheclass.lecture.Lecture;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.Timestamps;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/lectures")
@Tag(name = "Lectures")
class LectureController {

	private final LectureService lectures;

	LectureController(LectureService lectures) {
		this.lectures = lectures;
	}

	@PostMapping
	@Operation(summary = "Create a lecture", description = """
			Creates a lecture that has not started yet. `sourceUrl` is the lecture video: answers \
			link each citation to its moment in it. `topic` and `glossary` are optional: the glossary \
			helps the live transcription spell technical terms, and the topic frames the summaries.""")
	@ApiResponse(responseCode = "201", description = "Created; `Location` points to the lecture")
	ResponseEntity<LectureResponse> create(@Valid @RequestBody CreateLectureRequest request) {
		Lecture lecture = lectures.create(request.title().strip(), request.sourceUrl(), request.topic(),
				request.glossary());
		return ResponseEntity.created(URI.create("/lectures/" + lecture.id())).body(LectureResponse.of(lecture));
	}

	@GetMapping("/{id}")
	@Operation(summary = "Read a lecture", description = """
			Status (`CREATED`, `LIVE` or `FINISHED`), who feeds it and the lecture clock: how far \
			the lecture has gone, in milliseconds and as `hh:mm:ss`.""")
	LectureResponse get(@PathVariable UUID id) {
		return LectureResponse.of(lectures.get(LectureId.of(id)));
	}

	/**
	 * @param topic what the lecture is about, in a sentence or two
	 * @param glossary technical terms of the lecture, spelled as they should be written
	 */
	record CreateLectureRequest(@NotBlank @Size(max = 200) String title, @Size(max = 2000) String sourceUrl,
			@Size(max = 500) String topic, @Size(max = 50) List<@Size(max = 80) String> glossary) {
	}

	/**
	 * @param feed who sends the transcript ({@code REPLAY} or {@code EXTERNAL}); null until the
	 * lecture starts
	 * @param position the lecture clock formatted as {@code hh:mm:ss}
	 */
	record LectureResponse(UUID id, String title, String sourceUrl, String status, String feed, long positionMs,
			String position, Instant createdAt, Instant startedAt, Instant finishedAt, String topic,
			List<String> glossary) {

		static LectureResponse of(Lecture lecture) {
			return new LectureResponse(lecture.id().value(), lecture.title(), lecture.sourceUrl(),
					lecture.status().name(), (lecture.feed() != null) ? lecture.feed().name() : null,
					lecture.positionMs(), Timestamps.format(lecture.positionMs()), lecture.createdAt(),
					lecture.startedAt(), lecture.finishedAt(), lecture.topic(), lecture.glossary());
		}

	}

}
