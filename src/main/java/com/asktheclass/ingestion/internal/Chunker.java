package com.asktheclass.ingestion.internal;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.asktheclass.ingestion.Segment;
import com.asktheclass.shared.AskTheClassProperties;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.TokenCounter;
import org.springframework.stereotype.Component;

/**
 * Keeps one {@link ChunkAssembler} per live lecture. The open chunk lives in memory and is
 * lost on restart (an open point in docs/architecture.md).
 */
@Component
public class Chunker {

	private final Map<LectureId, ChunkAssembler> assemblers = new ConcurrentHashMap<>();

	private final AskTheClassProperties.Chunking settings;

	private final TokenCounter tokens;

	private final SentenceSplitter splitter = new SentenceSplitter();

	Chunker(AskTheClassProperties properties, TokenCounter tokens) {
		this.settings = properties.chunking();
		this.tokens = tokens;
	}

	public List<ClosedChunk> accept(LectureId lectureId, Segment segment) {
		ChunkAssembler assembler = assemblers.computeIfAbsent(lectureId, id -> newAssembler());
		synchronized (assembler) {
			return assembler.accept(segment);
		}
	}

	public List<ClosedChunk> flush(LectureId lectureId) {
		ChunkAssembler assembler = assemblers.remove(lectureId);
		if (assembler == null) {
			return List.of();
		}
		synchronized (assembler) {
			return assembler.flush();
		}
	}

	private ChunkAssembler newAssembler() {
		return new ChunkAssembler(settings.targetTokens(), settings.overlapSentences(), tokens, splitter);
	}

}
