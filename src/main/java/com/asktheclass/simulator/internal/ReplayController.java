package com.asktheclass.simulator.internal;

import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.AskTheClassProperties;
import com.asktheclass.shared.LectureId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Tag(name = "Replay")
class ReplayController {

	private final VttParser parser;

	private final LectureReplayer replayer;

	private final LectureService lectures;

	private final double defaultSpeed;

	ReplayController(VttParser parser, LectureReplayer replayer, LectureService lectures,
			AskTheClassProperties properties) {
		this.parser = parser;
		this.replayer = replayer;
		this.lectures = lectures;
		this.defaultSpeed = properties.simulator().defaultSpeed();
	}

	@PostMapping(path = "/lectures/{id}/simulate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@Operation(summary = "Replay a lecture from its captions", description = """
			Parses the uploaded WebVTT file, starts the lecture and delivers each caption at its end \
			time, so its text only exists once it has been said. Answers at once; follow the lecture \
			with `GET /lectures/{id}`. A file that cannot be parsed leaves the lecture not started.""")
	@ApiResponse(responseCode = "202", description = "Replay started; `Location` points to the lecture")
	@ApiResponse(responseCode = "409", description = "The lecture has already started")
	ResponseEntity<ReplayResponse> simulate(@PathVariable UUID id,
			@Parameter(description = "Captions in WebVTT (`.vtt`)") @RequestPart("file") MultipartFile file,
			@Parameter(description = "1 is real time, the default; 20 plays an hour in 3 minutes", example = "20")
			@RequestParam(required = false) @DecimalMin("0.1") @DecimalMax("1000") Double speed) throws IOException {
		double replaySpeed = (speed != null) ? speed : defaultSpeed;
		List<CaptionCue> cues;
		try (var reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)) {
			cues = parser.parse(reader);
		}
		if (cues.isEmpty()) {
			throw new VttParseException("The file has no cues");
		}

		LectureId lectureId = LectureId.of(id);
		lectures.start(lectureId, LectureFeed.REPLAY);
		replayer.replay(lectureId, cues, replaySpeed);

		long durationMs = cues.stream().mapToLong(CaptionCue::endMs).max().orElse(0);
		return ResponseEntity.accepted()
			.location(URI.create("/lectures/" + id))
			.body(new ReplayResponse(id, cues.size(), durationMs, replaySpeed, Math.round(durationMs / replaySpeed)));
	}

	/**
	 * @param lectureDurationMs end of the last cue
	 * @param replayDurationMs how long the replay takes at this speed
	 */
	record ReplayResponse(UUID lectureId, int cues, long lectureDurationMs, double speed, long replayDurationMs) {
	}

}
