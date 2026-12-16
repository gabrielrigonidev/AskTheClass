package com.asktheclass.transcription.internal;

import java.io.IOException;
import java.util.UUID;

import com.asktheclass.shared.LectureId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Tag(name = "Live audio")
class AudioController {

	private final AudioPieceService pieces;

	AudioController(AudioPieceService pieces) {
		this.pieces = pieces;
	}

	@PostMapping(path = "/lectures/{id}/audio", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@Operation(summary = "Transcribe a piece of live audio", description = """
			Transcribes a piece of the lecture's audio and adds its text to the lecture, from \
			`offsetMs` to `offsetMs` plus the piece's duration. Pieces are sent one at a time and in \
			order; the first one with speech starts the lecture. A piece with no speech returns empty \
			`text` and adds nothing. The audio is not stored.""")
	@ApiResponse(responseCode = "200", description = "Transcribed; `text` is empty when the piece had no speech")
	@ApiResponse(responseCode = "409",
			description = "The lecture is replayed or finished, or the piece starts behind the lecture clock")
	@ApiResponse(responseCode = "502", description = "The transcription model failed; the piece can be sent again")
	@ApiResponse(responseCode = "503", description = "No transcription model is configured")
	TranscribedPiece transcribe(@PathVariable UUID id,
			@Parameter(description = "Opus in Ogg or 16-bit PCM WAV, up to 30 seconds") @RequestPart("audio") MultipartFile audio,
			@Parameter(description = "Start of the piece, in milliseconds from the start of the capture",
					example = "15000") @RequestParam @PositiveOrZero long offsetMs)
			throws IOException {
		return pieces.transcribe(LectureId.of(id), audio.getBytes(), offsetMs);
	}

}
