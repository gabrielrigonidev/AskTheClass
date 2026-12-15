package com.asktheclass.simulator.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class VttParserTest {

	private final VttParser parser = new VttParser();

	private List<CaptionCue> parse(String vtt) {
		return parser.parse(new StringReader(vtt));
	}

	@Test
	void parsesCuesWithAndWithoutIdentifiers() {
		List<CaptionCue> cues = parse("""
				WEBVTT

				1
				00:00:01.000 --> 00:00:04.500
				Hello there.

				00:00:05.000 --> 00:00:07.250 align:start position:10%
				Second cue
				on two lines.
				""");

		assertThat(cues).containsExactly(new CaptionCue(1000, 4500, "Hello there."),
				new CaptionCue(5000, 7250, "Second cue on two lines."));
	}

	@Test
	void acceptsTimestampsWithoutHoursAndWithCommaSeparator() {
		List<CaptionCue> cues = parse("""
				WEBVTT

				01:30.000 --> 01:02:05,250
				Mixed formats.
				""");

		assertThat(cues).containsExactly(new CaptionCue(90_000, 3_725_250, "Mixed formats."));
	}

	@Test
	void skipsNoteStyleAndRegionBlocks() {
		List<CaptionCue> cues = parse("""
				WEBVTT - with a title
				Kind: captions

				NOTE this is a comment
				that spans two lines

				STYLE
				::cue { color: yellow }

				REGION
				id:left

				00:00:01.000 --> 00:00:02.000
				Only cue.
				""");

		assertThat(cues).extracting(CaptionCue::text).containsExactly("Only cue.");
	}

	@Test
	void removesMarkupAndDecodesEntities() {
		List<CaptionCue> cues = parse("""
				WEBVTT

				00:00:01.000 --> 00:00:03.000
				<v Lecturer>Q&amp;A about <i>vectors</i> &lt;3<00:00:02.000> later
				""");

		assertThat(cues).extracting(CaptionCue::text).containsExactly("Q&A about vectors <3 later");
	}

	@Test
	void handlesByteOrderMarkAndWindowsLineEndings() {
		List<CaptionCue> cues = parse("\uFEFFWEBVTT\r\n\r\n00:01.000 --> 00:02.000\r\nHi.\r\n");

		assertThat(cues).containsExactly(new CaptionCue(1000, 2000, "Hi."));
	}

	@Test
	void skipsCuesWithoutText() {
		List<CaptionCue> cues = parse("""
				WEBVTT

				00:00:01.000 --> 00:00:02.000
				<i></i>

				00:00:02.000 --> 00:00:03.000
				Kept.
				""");

		assertThat(cues).extracting(CaptionCue::text).containsExactly("Kept.");
	}

	@Test
	void rejectsFileWithoutHeader() {
		assertThatExceptionOfType(VttParseException.class)
			.isThrownBy(() -> parse("00:00:01.000 --> 00:00:02.000\nHi.\n"))
			.withMessageContaining("line 1")
			.withMessageContaining("WEBVTT");
	}

	@Test
	void rejectsInvalidTimestampWithItsLine() {
		assertThatExceptionOfType(VttParseException.class).isThrownBy(() -> parse("""
				WEBVTT

				00:00:01.000 --> 00:00:61.000
				Hi.
				""")).withMessageContaining("line 3");
	}

	@Test
	void rejectsCueThatEndsBeforeItStarts() {
		assertThatExceptionOfType(VttParseException.class).isThrownBy(() -> parse("""
				WEBVTT

				00:00:05.000 --> 00:00:04.000
				Hi.
				""")).withMessageContaining("ends before it starts");
	}

	@Test
	void rejectsBlockWithoutTiming() {
		assertThatExceptionOfType(VttParseException.class).isThrownBy(() -> parse("""
				WEBVTT

				just some text
				and more text
				""")).withMessageContaining("line 3");
	}

	@Test
	void parsesTheSampleLecture() throws IOException {
		List<CaptionCue> cues = parser
			.parse(Files.newBufferedReader(Path.of("datasets/lectures/sample-lecture.vtt")));

		assertThat(cues).hasSize(41);
		assertThat(cues.getFirst())
			.isEqualTo(new CaptionCue(1000, 4500, "Good morning, everyone. Today we are going to talk about"));
		assertThat(cues.get(24).text()).isEqualTo("Here is a question that comes up every year in Q&A.");
		assertThat(cues.getLast().endMs()).isEqualTo(177_000);
	}

	@Test
	void removesNonSpeechAnnotationsButKeepsSpeakerLabels() {
		List<CaptionCue> cues = parse("""
				WEBVTT

				00:00:00.000 --> 00:00:04.000
				[SQUEAKING]
				[RUSTLING] [CLICKING]

				00:00:04.000 --> 00:00:06.000
				AUDIENCE: Why does this [INAUDIBLE]?

				00:00:06.000 --> 00:00:08.000
				RAMA RAMAKRISHNAN: Good question.
				""");

		assertThat(cues).extracting(CaptionCue::text)
			.containsExactly("AUDIENCE: Why does this?", "RAMA RAMAKRISHNAN: Good question.");
	}

	@Test
	void parsesTheMitLecture() throws IOException {
		List<CaptionCue> cues = parser
			.parse(Files.newBufferedReader(Path.of("datasets/lectures/mit-15773-sp24-lec06-embeddings.vtt")));

		assertThat(cues).hasSize(1820);
		assertThat(cues.getFirst())
			.isEqualTo(new CaptionCue(20_405, 22_280, "RAMA RAMAKRISHNAN: We'll continue our journey"));
		assertThat(cues.getLast()).isEqualTo(new CaptionCue(4_653_670, 4_655_880, "Have a good rest of the week."));
		assertThat(cues).extracting(CaptionCue::text).noneMatch(text -> text.contains("["));
	}

}
