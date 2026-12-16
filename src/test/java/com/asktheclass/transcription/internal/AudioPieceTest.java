package com.asktheclass.transcription.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import com.asktheclass.IntegrationTest;
import com.asktheclass.ScriptedTranscriptionModel;
import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.ingestion.TranscriptExcerpt;
import com.asktheclass.lecture.Lecture;
import com.asktheclass.lecture.LectureFeed;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.lecture.LectureStatus;
import com.asktheclass.shared.LectureId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.OpenAiAudioTranscriptionOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@IntegrationTest
class AudioPieceTest {

	private static final long PIECE_MS = 15_000;

	@Autowired
	MockMvcTester mvc;

	@Autowired
	LectureService lectures;

	@Autowired
	SegmentIngestionService ingestion;

	@Autowired
	ScriptedTranscriptionModel transcription;

	@BeforeEach
	void resetModel() {
		transcription.reset();
	}

	@Test
	void eachPieceBecomesASegmentAtItsOffset() {
		LectureId id = lectures
			.create("Live audio", null, "Word embeddings", List.of("GloVe", "word2vec"))
			.id();
		transcription.script("Word vectors place similar words close together.",
				"GloVe counts how often words appear together.");

		assertThat(send(id, Wavs.silence(16_000, PIECE_MS), 0)).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.startMs").isEqualTo(0);
				assertThat(json).extractingPath("$.endMs").isEqualTo(15_000);
				assertThat(json).extractingPath("$.text")
					.isEqualTo("Word vectors place similar words close together.");
			});
		// A silent stretch was skipped by the panel: the next piece starts later.
		assertThat(send(id, Wavs.silence(16_000, PIECE_MS), 20_000)).hasStatusOk();

		Lecture lecture = lectures.get(id);
		assertThat(lecture.status()).isEqualTo(LectureStatus.LIVE);
		assertThat(lecture.feed()).isEqualTo(LectureFeed.EXTERNAL);
		assertThat(lecture.positionMs()).isEqualTo(35_000);
		assertThat(ingestion.textBetween(id, 0, 35_000)).map(TranscriptExcerpt::text)
			.hasValue("Word vectors place similar words close together. GloVe counts how often words appear together.");

		List<OpenAiAudioTranscriptionOptions> calls = transcription.calls();
		assertThat(calls).extracting(OpenAiAudioTranscriptionOptions::getModel).containsOnly("gpt-transcribe");
		assertThat(calls).extracting(OpenAiAudioTranscriptionOptions::getLanguage).containsOnly("en");
		assertThat(calls.get(0).getPrompt()).isEqualTo("Glossary: GloVe, word2vec.");
		assertThat(calls.get(1).getPrompt()).isEqualTo(
				"Glossary: GloVe, word2vec. Previously: Word vectors place similar words close together.");
		assertThat(transcription.fileNames()).containsOnly("piece.wav");
	}

	@Test
	void anOpusPieceLastsWhatItsOggPagesSay() throws Exception {
		LectureId id = lectures.create("Opus", null).id();
		transcription.script("A short tone.");

		assertThat(send(id, OggOpusAudioTest.toneFromThePanel(), 3_000)).hasStatusOk()
			.bodyJson()
			.extractingPath("$.endMs")
			.isEqualTo(4_000);
		assertThat(transcription.fileNames()).containsExactly("piece.ogg");
		assertThat(lectures.get(id).positionMs()).isEqualTo(4_000);
	}

	@Test
	void aPieceWithNoSpeechAddsNothing() {
		LectureId id = lectures.create("Silence", null).id();
		transcription.script("");

		assertThat(send(id, Wavs.silence(16_000, PIECE_MS), 0)).hasStatusOk()
			.bodyJson()
			.extractingPath("$.text")
			.isEqualTo("");

		Lecture lecture = lectures.get(id);
		assertThat(lecture.status()).isEqualTo(LectureStatus.CREATED);
		assertThat(lecture.positionMs()).isZero();
		assertThat(transcription.calls()).singleElement()
			.extracting(OpenAiAudioTranscriptionOptions::getPrompt)
			.isNull();
	}

	@Test
	void aPieceSentAgainIsRejectedWithoutTranscribingIt() {
		LectureId id = lectures.create("Sent twice", null).id();
		transcription.script("The first piece.");
		assertThat(send(id, Wavs.silence(16_000, PIECE_MS), 0)).hasStatusOk();

		assertThat(send(id, Wavs.silence(16_000, PIECE_MS), 0)).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.extractingPath("$.detail")
			.asString()
			.contains("behind the lecture clock");
		assertThat(transcription.calls()).hasSize(1);
		assertThat(lectures.get(id).positionMs()).isEqualTo(PIECE_MS);
	}

	@Test
	void replayedAndFinishedLecturesTakeNoAudio() {
		LectureId replayed = lectures.create("Replayed", null).id();
		lectures.start(replayed, LectureFeed.REPLAY);
		assertThat(send(replayed, Wavs.silence(16_000, PIECE_MS), 0)).hasStatus(HttpStatus.CONFLICT);

		LectureId finished = lectures.create("Finished", null).id();
		lectures.start(finished, LectureFeed.EXTERNAL);
		ingestion.finish(finished, LectureFeed.EXTERNAL);
		assertThat(send(finished, Wavs.silence(16_000, PIECE_MS), 0)).hasStatus(HttpStatus.CONFLICT);

		assertThat(transcription.calls()).isEmpty();
	}

	@Test
	void invalidAudioIsRejectedWithoutTranscribingIt() {
		LectureId id = lectures.create("Invalid audio", null).id();

		assertThat(send(id, "not audio".getBytes(), 0)).hasStatus(HttpStatus.BAD_REQUEST)
			.hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
		assertThat(send(id, Wavs.silence(16_000, 31_000), 0)).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.detail")
			.asString()
			.contains("at most 30 seconds");
		assertThat(send(id, Wavs.silence(16_000, PIECE_MS), -1)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(LectureId.of(UUID.randomUUID()), Wavs.silence(16_000, PIECE_MS), 0))
			.hasStatus(HttpStatus.NOT_FOUND);

		assertThat(transcription.calls()).isEmpty();
	}

	@Test
	void aFailedTranscriptionCanBeSentAgain() {
		LectureId id = lectures.create("Provider down", null).id();
		transcription.script(ScriptedTranscriptionModel.FAIL, "Back again.");

		assertThat(send(id, Wavs.silence(16_000, PIECE_MS), 0)).hasStatus(HttpStatus.BAD_GATEWAY)
			.hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
		assertThat(lectures.get(id).status()).isEqualTo(LectureStatus.CREATED);

		assertThat(send(id, Wavs.silence(16_000, PIECE_MS), 0)).hasStatusOk();
		assertThat(lectures.get(id).positionMs()).isEqualTo(PIECE_MS);
	}

	private MvcTestResult send(LectureId id, byte[] wav, long offsetMs) {
		return mvc.post()
			.uri("/lectures/{id}/audio", id.value())
			.multipart()
			.file(new MockMultipartFile("audio", "piece.wav", "audio/wav", wav))
			.param("offsetMs", String.valueOf(offsetMs))
			.exchange();
	}

}
