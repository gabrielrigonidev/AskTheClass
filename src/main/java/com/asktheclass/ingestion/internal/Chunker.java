package com.asktheclass.ingestion.internal;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.asktheclass.ingestion.Segment;
import com.asktheclass.shared.AskTheClassProperties;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.TokenCounter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Keeps one {@link ChunkAssembler} per live lecture, as a cache of what is stored.
 * <p>
 * The open chunk lives in memory, so it can fall out of step with the database: a
 * transaction can roll back after the assembler took its segment, and a restart loses the
 * assembler. Callers hold the lecture row lock, and every call first checks that the
 * assembler has taken exactly the segments stored before the current one. If not, the
 * assembler is rebuilt from the stored segments; the chunks it closes on the way are
 * already stored and are dropped.
 */
@Component
public class Chunker {

	private static final Logger log = LoggerFactory.getLogger(Chunker.class);

	private final Map<LectureId, Buffer> buffers = new ConcurrentHashMap<>();

	private final AskTheClassProperties.Chunking settings;

	private final TokenCounter tokens;

	private final SegmentRepository segments;

	private final ChunkRepository chunks;

	private final SentenceSplitter splitter = new SentenceSplitter();

	Chunker(AskTheClassProperties properties, TokenCounter tokens, SegmentRepository segments,
			ChunkRepository chunks) {
		this.settings = properties.chunking();
		this.tokens = tokens;
		this.segments = segments;
		this.chunks = chunks;
	}

	/**
	 * Takes a segment that was just stored and returns the chunks it closes. The caller
	 * holds the lecture row lock until its transaction ends.
	 */
	public List<ClosedChunk> accept(LectureId lectureId, Segment segment) {
		Buffer buffer = synced(lectureId, segments.countByLecture(lectureId) - 1);
		synchronized (buffer) {
			buffer.segmentsTaken++;
			return buffer.assembler.accept(segment);
		}
	}

	/**
	 * Closes the open chunk at the end of a lecture. The caller holds the lecture row lock
	 * until its transaction ends.
	 */
	public List<ClosedChunk> flush(LectureId lectureId) {
		Buffer buffer = synced(lectureId, segments.countByLecture(lectureId));
		buffers.remove(lectureId);
		synchronized (buffer) {
			return buffer.assembler.flush();
		}
	}

	/**
	 * Returns the buffer of a lecture, rebuilt unless it has taken exactly the first
	 * {@code segmentCount} stored segments.
	 */
	private Buffer synced(LectureId lectureId, long segmentCount) {
		Buffer buffer = buffers.get(lectureId);
		if (buffer != null) {
			synchronized (buffer) {
				if (buffer.segmentsTaken == segmentCount) {
					return buffer;
				}
			}
		}
		Buffer rebuilt = rebuild(lectureId, segmentCount);
		buffers.put(lectureId, rebuilt);
		return rebuilt;
	}

	private Buffer rebuild(LectureId lectureId, long segmentCount) {
		Buffer buffer = new Buffer(
				new ChunkAssembler(settings.targetTokens(), settings.overlapSentences(), tokens, splitter));
		if (segmentCount == 0) {
			return buffer;
		}
		long closed = 0;
		for (Segment segment : segments.findFirstByLecture(lectureId, segmentCount)) {
			buffer.segmentsTaken++;
			closed += buffer.assembler.accept(segment).size();
		}
		long stored = chunks.countByLecture(lectureId);
		if (closed == stored) {
			log.info("Rebuilt the chunk buffer of lecture {} from {} stored segments", lectureId, segmentCount);
		}
		else {
			log.warn("Rebuilt the chunk buffer of lecture {} from {} stored segments, which close {} chunks "
					+ "where {} are stored; did the chunking settings change?", lectureId, segmentCount, closed,
					stored);
		}
		return buffer;
	}

	/**
	 * An assembler and the number of segments it has taken, including any whose
	 * transaction has not committed yet.
	 */
	private static final class Buffer {

		private final ChunkAssembler assembler;

		private long segmentsTaken;

		private Buffer(ChunkAssembler assembler) {
			this.assembler = assembler;
		}

	}

}
