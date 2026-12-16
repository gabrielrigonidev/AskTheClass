package com.asktheclass.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.asktheclass.ApiTestSupport;
import com.asktheclass.IntegrationTest;
import com.asktheclass.TestReplayConfiguration.ChunkCreatedRecorder;
import com.asktheclass.ingestion.ChunkCreated;
import com.asktheclass.shared.LectureId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Milestone 2 acceptance: a caption file replayed through the API becomes chunks with
 * correct timestamps.
 */
@IntegrationTest
class SimulatedLectureTest {

	private static final Path SAMPLE = Path.of("datasets/lectures/sample-lecture.vtt");

	/** MIT 15.773 Hands-On Deep Learning, Spring 2024, lecture 6 (CC BY-NC-SA 4.0). */
	private static final Path MIT_LECTURE = Path.of("datasets/lectures/mit-15773-sp24-lec06-embeddings.vtt");

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ChunkCreatedRecorder recorder;

	record Row(int seq, long startMs, long endMs, String text, int tokenCount) {
	}

	record Replay(UUID lectureId, List<Row> segments, List<Row> chunks) {
	}

	@Test
	void replayTurnsTheSampleLectureIntoChunksWithCorrectTimestamps() throws IOException {
		Replay replay = replayToTheEnd(SAMPLE, 41, 177_000);

		assertThat(replay.chunks()).hasSizeGreaterThanOrEqualTo(5);
		assertThat(replay.chunks().getFirst().startMs()).isEqualTo(1000);
		// The sentence said between 01:15.5 and 01:20.5 is in a chunk covering that time.
		assertSentenceCovered(replay, "king minus man plus woman", 75_500, 80_500);
	}

	@Test
	void replayTurnsARealLectureIntoChunksWithCorrectTimestamps() throws IOException {
		Replay replay = replayToTheEnd(MIT_LECTURE, 1820, 4_655_880);

		assertThat(replay.chunks()).hasSizeGreaterThan(100);
		assertThat(replay.chunks().getFirst().startMs()).isEqualTo(20_405);
		// "And today, we will talk about embeddings, or to be more precise, standalone
		// embeddings." spans two cues, from 00:28.760 to 00:34.170.
		assertSentenceCovered(replay, "or to be more precise, standalone embeddings", 28_760, 34_170);
		// Retrieval embeds every chunk asynchronously, after the ingestion transactions commit.
		await().atMost(Duration.ofSeconds(60)).until(() -> embeddedChunks(replay.lectureId()) == replay.chunks().size());
	}

	@Test
	void aLectureIsReplayedOnlyOnce() throws IOException {
		UUID id = ApiTestSupport.createLecture(mvc, "Replayed twice");
		byte[] vtt = Files.readAllBytes(SAMPLE);

		assertThat(simulate(id, vtt)).hasStatus(HttpStatus.ACCEPTED);
		assertThat(simulate(id, vtt)).hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void aReplayedLectureTakesNoExternalSegments() throws IOException {
		UUID id = ApiTestSupport.createLecture(mvc, "Replay with a stray client");
		assertThat(simulate(id, Files.readAllBytes(SAMPLE))).hasStatus(HttpStatus.ACCEPTED);

		// A segment far ahead would move the clock past the replay's next cue and stop the replay.
		assertThat(mvc.post().uri("/lectures/{id}/segments", id).contentType(MediaType.APPLICATION_JSON).content("""
				{"startMs": 0, "endMs": 9000000, "text": "Stray segment."}
				""")).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.extractingPath("$.detail")
			.asString()
			.contains("fed by REPLAY");
		assertThat(mvc.post().uri("/lectures/{id}/finish", id)).hasStatus(HttpStatus.CONFLICT);

		await().atMost(Duration.ofSeconds(60)).until(() -> "FINISHED".equals(status(id)));
		assertThat(positionMs(id)).isEqualTo(177_000);
	}

	@Test
	void anInvalidFileIsRejectedAndTheLectureStaysCreated() {
		UUID id = ApiTestSupport.createLecture(mvc, "Bad file");

		assertThat(simulate(id, "not captions".getBytes(StandardCharsets.UTF_8))).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.detail")
			.asString()
			.contains("WEBVTT");
		assertThat(status(id)).isEqualTo("CREATED");
	}

	@Test
	void aSpeedOutOfRangeIsRejected() throws IOException {
		UUID id = ApiTestSupport.createLecture(mvc, "Too slow");

		assertThat(mvc.post()
			.uri("/lectures/{id}/simulate?speed=0", id)
			.multipart()
			.file(vttFile(Files.readAllBytes(SAMPLE)))).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(status(id)).isEqualTo("CREATED");
	}

	/**
	 * Replays a file through the API, waits for the lecture to finish and checks what holds
	 * for any lecture: every cue stored, the clock at the last cue, chunks numbered and
	 * overlapping in order, every chunk covering the time of its text, one event per chunk.
	 */
	private Replay replayToTheEnd(Path file, int expectedCues, long lastCueEndMs) throws IOException {
		UUID id = ApiTestSupport.createLecture(mvc, file.getFileName().toString());

		assertThat(simulate(id, Files.readAllBytes(file))).hasStatus(HttpStatus.ACCEPTED)
			.bodyJson()
			.extractingPath("$.cues")
			.isEqualTo(expectedCues);
		await().atMost(Duration.ofSeconds(120)).until(() -> "FINISHED".equals(status(id)));

		List<Row> segments = jdbc.sql("""
				SELECT 0 AS seq, start_ms, end_ms, text, 0 AS token_count
				FROM transcript_segment WHERE lecture_id = :id ORDER BY end_ms, id
				""").param("id", id).query(Row.class).list();
		List<Row> chunks = jdbc
			.sql("SELECT seq, start_ms, end_ms, text, token_count FROM chunk WHERE lecture_id = :id ORDER BY seq")
			.param("id", id)
			.query(Row.class)
			.list();

		assertThat(segments).hasSize(expectedCues);
		assertThat(positionMs(id)).isEqualTo(lastCueEndMs);

		assertThat(chunks).extracting(Row::seq)
			.containsExactlyElementsOf(IntStream.range(0, chunks.size()).boxed().toList());
		assertThat(chunks.getLast().endMs()).isEqualTo(lastCueEndMs);
		for (int i = 1; i < chunks.size(); i++) {
			Row previous = chunks.get(i - 1);
			Row chunk = chunks.get(i);
			assertThat(chunk.endMs()).isGreaterThanOrEqualTo(previous.endMs());
			// One sentence of overlap: each chunk starts inside the previous one.
			assertThat(chunk.startMs()).isLessThanOrEqualTo(previous.endMs());
		}
		assertChunksCoverTheirText(segments, chunks);

		List<ChunkCreated> events = recorder.forLecture(LectureId.of(id));
		assertThat(events).extracting(ChunkCreated::seq, ChunkCreated::startMs, ChunkCreated::endMs, ChunkCreated::text)
			.containsExactlyElementsOf(chunks.stream()
				.map(chunk -> tuple(chunk.seq(), chunk.startMs(), chunk.endMs(), chunk.text()))
				.toList());

		return new Replay(id, segments, chunks);
	}

	/**
	 * Every cue ends up whole in a chunk that covers its time (the overlap keeps a cue split
	 * between two sentences whole in the second chunk), and a chunk never holds text from
	 * outside its time range. The second check only uses cues whose text occurs once in the
	 * whole transcript: lecturers repeat themselves ("Yeah.", or a phrase said again later
	 * with different cue breaks).
	 */
	private static void assertChunksCoverTheirText(List<Row> segments, List<Row> chunks) {
		String transcript = segments.stream().map(Row::text).collect(Collectors.joining(" "));
		for (Row segment : segments) {
			List<Row> containing = chunks.stream().filter(chunk -> chunk.text().contains(segment.text())).toList();
			assertThat(containing).as("chunks holding '%s'", segment.text())
				.anySatisfy(chunk -> assertCovers(chunk, segment));
			if (occurrences(transcript, segment.text()) == 1) {
				assertThat(containing).as("chunks holding '%s'", segment.text())
					.allSatisfy(chunk -> assertCovers(chunk, segment));
			}
		}
	}

	private static int occurrences(String text, String part) {
		int count = 0;
		for (int index = text.indexOf(part); index >= 0; index = text.indexOf(part, index + 1)) {
			count++;
		}
		return count;
	}

	private static void assertCovers(Row chunk, Row segment) {
		assertThat(chunk.startMs()).as("start of chunk %d", chunk.seq()).isLessThanOrEqualTo(segment.startMs());
		assertThat(chunk.endMs()).as("end of chunk %d", chunk.seq()).isGreaterThanOrEqualTo(segment.endMs());
	}

	private static void assertSentenceCovered(Replay replay, String text, long saidFromMs, long saidUntilMs) {
		assertThat(replay.chunks()).filteredOn(chunk -> chunk.text().contains(text))
			.isNotEmpty()
			.allSatisfy(chunk -> {
				assertThat(chunk.startMs()).isLessThanOrEqualTo(saidFromMs);
				assertThat(chunk.endMs()).isGreaterThanOrEqualTo(saidUntilMs);
			});
	}

	private MvcTestResult simulate(UUID id, byte[] content) {
		return mvc.post().uri("/lectures/{id}/simulate?speed=1000", id).multipart().file(vttFile(content)).exchange();
	}

	private static MockMultipartFile vttFile(byte[] content) {
		return new MockMultipartFile("file", "lecture.vtt", "text/vtt", content);
	}

	private String status(UUID id) {
		return jdbc.sql("SELECT status FROM lecture WHERE id = :id").param("id", id).query(String.class).single();
	}

	private long embeddedChunks(UUID id) {
		return jdbc.sql("SELECT count(*) FROM chunk_embedding WHERE lecture_id = :id")
			.param("id", id)
			.query(Long.class)
			.single();
	}

	private long positionMs(UUID id) {
		return jdbc.sql("SELECT position_ms FROM lecture WHERE id = :id").param("id", id).query(Long.class).single();
	}

}
