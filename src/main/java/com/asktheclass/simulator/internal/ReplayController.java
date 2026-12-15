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

	/**
	 * Parses the uploaded captions, starts the lecture and replays it in the background.
	 * The file is validated before the lecture starts, so a bad file leaves it CREATED.
	 */
	@PostMapping(path = "/lectures/{id}/simulate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<ReplayResponse> simulate(@PathVariable UUID id, @RequestPart("file") MultipartFile file,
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
