package com.asktheclass.qa.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.asktheclass.retrieval.RetrievedChunk;
import com.asktheclass.shared.Timestamps;

/**
 * Builds the prompt of an answer: rules in the system message, the numbered spans and the
 * question in the user message (ADR 0006).
 * <p>
 * Spans are numbered {@code [C1]}, {@code [C2]}... in the order given, nearest first. When the
 * spans do not answer the question, the model replies with {@link #NOT_COVERED} and the
 * application shows its own message instead (ADR 0011).
 */
final class PromptBuilder {

	/** What the model replies, alone, when the spans do not answer the question. */
	static final String NOT_COVERED = "NOT_COVERED";

	private static final String SYSTEM = """
			You answer a student's question during a live lecture. The transcript spans in the \
			user message are the parts of what the lecturer has said so far that are closest \
			to the question.

			Rules:
			- Use only the spans. Do not add facts from your own knowledge, even if you know them.
			- Cite every span you use by its id in square brackets, for example [C1] or [C1][C3].
			- If the spans do not answer the question, reply with exactly %s and nothing else.
			- Answer in the language of the question, in at most 120 words of plain text: no Markdown, no LaTeX.
			""".formatted(NOT_COVERED);

	BuiltPrompt build(String question, List<RetrievedChunk> spans) {
		Map<String, RetrievedChunk> byId = new LinkedHashMap<>();
		StringBuilder user = new StringBuilder("Transcript spans:\n");
		for (RetrievedChunk span : spans) {
			String id = "C" + (byId.size() + 1);
			byId.put(id, span);
			user.append("\n[")
				.append(id)
				.append("] ")
				.append(Timestamps.format(span.startMs()))
				.append(" to ")
				.append(Timestamps.format(span.endMs()))
				.append(span.source() == RetrievedChunk.Source.RECENT ? ", just said" : "")
				.append(":\n")
				.append(span.text().strip())
				.append('\n');
		}
		user.append("\nQuestion: ").append(question.strip());
		return new BuiltPrompt(SYSTEM, user.toString(), byId);
	}

	/**
	 * @param spans the spans by the id the prompt gave them
	 */
	record BuiltPrompt(String system, String user, Map<String, RetrievedChunk> spans) {

		BuiltPrompt {
			spans = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(spans));
		}

	}

}
