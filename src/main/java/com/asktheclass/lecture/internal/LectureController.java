package com.asktheclass.lecture.internal;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import com.asktheclass.lecture.Lecture;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.Timestamps;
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
class LectureController {

	private final LectureService lectures;

	LectureController(LectureService lectures) {
		this.lectures = lectures;
	}

	@PostMapping
	ResponseEntity<LectureResponse> create(@Valid @RequestBody CreateLectureRequest request) {
		Lecture lecture = lectures.create(request.title().strip(), request.sourceUrl());
		return ResponseEntity.created(URI.create("/lectures/" + lecture.id())).body(LectureResponse.of(lecture));
	}

	@GetMapping("/{id}")
	LectureResponse get(@PathVariable UUID id) {
		return LectureResponse.of(lectures.get(LectureId.of(id)));
	}

	record CreateLectureRequest(@NotBlank @Size(max = 200) String title, @Size(max = 2000) String sourceUrl) {
	}

	/**
	 * @param feed who sends the transcript ({@code REPLAY} or {@code EXTERNAL}); null until the
	 * lecture starts
	 * @param position the lecture clock formatted as {@code hh:mm:ss}
	 */
	record LectureResponse(UUID id, String title, String sourceUrl, String status, String feed, long positionMs,
			String position, Instant createdAt, Instant startedAt, Instant finishedAt) {

		static LectureResponse of(Lecture lecture) {
			return new LectureResponse(lecture.id().value(), lecture.title(), lecture.sourceUrl(),
					lecture.status().name(), (lecture.feed() != null) ? lecture.feed().name() : null,
					lecture.positionMs(), Timestamps.format(lecture.positionMs()), lecture.createdAt(),
					lecture.startedAt(), lecture.finishedAt());
		}

	}

}
