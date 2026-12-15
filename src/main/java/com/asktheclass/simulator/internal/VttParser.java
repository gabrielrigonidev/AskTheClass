package com.asktheclass.simulator.internal;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Reads WebVTT captions into cues with plain text.
 * <p>
 * Supported: the {@code WEBVTT} header, cue identifiers, cue settings after the timing,
 * timestamps with or without hours, and {@code NOTE}, {@code STYLE} and {@code REGION}
 * blocks (skipped). Markup such as {@code <v Speaker>}, {@code <i>} or inline timestamps,
 * and non-speech annotations such as {@code [INAUDIBLE]}, are removed, and entities are
 * decoded. Speaker labels such as {@code AUDIENCE:} are kept: questions from the room are
 * part of the lecture. Cues are returned in file order; cues broken mid-sentence are not
 * merged, because the chunker joins sentences across segments.
 */
@Component
class VttParser {

	private static final Pattern TIMESTAMP = Pattern.compile("(?:(\\d+):)?(\\d{2}):(\\d{2})[.,](\\d{3})");

	private static final Pattern TAG = Pattern.compile("<[^>]*>");

	/** Non-speech annotations such as [INAUDIBLE] or [LAUGHTER]. */
	private static final Pattern SOUND_ANNOTATION = Pattern.compile("\\[[A-Z][A-Z ]*\\]");

	private static final Pattern WHITESPACE = Pattern.compile("\\s+");

	/** Space left before punctuation, as in "this [INAUDIBLE]." once the annotation is gone. */
	private static final Pattern SPACE_BEFORE_PUNCTUATION = Pattern.compile(" ([.,!?;:])");

	List<CaptionCue> parse(Reader source) {
		List<String> lines = readLines(source);
		if (lines.isEmpty() || !isHeader(lines.getFirst())) {
			throw VttParseException.atLine(1, "the file must start with WEBVTT");
		}

		List<CaptionCue> cues = new ArrayList<>();
		int index = skipBlock(lines, 0);
		while (index < lines.size()) {
			if (lines.get(index).isBlank()) {
				index++;
				continue;
			}
			int end = skipBlock(lines, index);
			parseBlock(lines, index, end).ifPresent(cues::add);
			index = end;
		}
		return cues;
	}

	private Optional<CaptionCue> parseBlock(List<String> lines, int start, int end) {
		String first = lines.get(start);
		if (startsWithKeyword(first, "NOTE") || startsWithKeyword(first, "STYLE")
				|| startsWithKeyword(first, "REGION")) {
			return Optional.empty();
		}
		int timing = start;
		if (!first.contains("-->")) {
			timing = start + 1;
			if (timing >= end || !lines.get(timing).contains("-->")) {
				throw VttParseException.atLine(start + 1, "expected a cue timing line (start --> end)");
			}
		}

		String[] parts = lines.get(timing).split("-->", 2);
		String[] right = parts[1].strip().split("\\s+", 2);
		long startMs = parseTimestamp(parts[0].strip(), timing + 1);
		long endMs = parseTimestamp(right[0], timing + 1);
		if (endMs < startMs) {
			throw VttParseException.atLine(timing + 1, "cue ends before it starts");
		}

		String text = clean(String.join(" ", lines.subList(timing + 1, end)));
		return text.isEmpty() ? Optional.empty()
				: Optional.of(new CaptionCue(startMs, endMs, text));
	}

	private static long parseTimestamp(String value, int line) {
		Matcher matcher = TIMESTAMP.matcher(value);
		if (!matcher.matches()) {
			throw VttParseException.atLine(line, "invalid timestamp '" + value + "'");
		}
		long hours = (matcher.group(1) != null) ? Long.parseLong(matcher.group(1)) : 0;
		long minutes = Long.parseLong(matcher.group(2));
		long seconds = Long.parseLong(matcher.group(3));
		if (minutes > 59 || seconds > 59) {
			throw VttParseException.atLine(line, "invalid timestamp '" + value + "'");
		}
		return ((hours * 60 + minutes) * 60 + seconds) * 1000 + Long.parseLong(matcher.group(4));
	}

	private static String clean(String payload) {
		String text = TAG.matcher(payload).replaceAll(" ");
		text = SOUND_ANNOTATION.matcher(text).replaceAll(" ");
		text = text.replace("&lt;", "<")
			.replace("&gt;", ">")
			.replace("&nbsp;", " ")
			.replace("&lrm;", "")
			.replace("&rlm;", "")
			.replace("&quot;", "\"")
			.replace("&#39;", "'")
			.replace("&amp;", "&");
		text = WHITESPACE.matcher(text).replaceAll(" ");
		return SPACE_BEFORE_PUNCTUATION.matcher(text).replaceAll("$1").strip();
	}

	/** Index of the first blank line at or after {@code start}, or the end of the file. */
	private static int skipBlock(List<String> lines, int start) {
		int index = start;
		while (index < lines.size() && !lines.get(index).isBlank()) {
			index++;
		}
		return index;
	}

	private static boolean isHeader(String line) {
		String header = line.startsWith("\uFEFF") ? line.substring(1) : line;
		return startsWithKeyword(header, "WEBVTT");
	}

	private static boolean startsWithKeyword(String line, String keyword) {
		return line.startsWith(keyword)
				&& (line.length() == keyword.length() || Character.isWhitespace(line.charAt(keyword.length())));
	}

	private static List<String> readLines(Reader source) {
		try (BufferedReader reader = new BufferedReader(source)) {
			return reader.lines().toList();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
