package com.asktheclass.ingestion;

import java.util.UUID;

import com.asktheclass.shared.LectureId;

/**
 * Published when a chunk closes. Carries the text so that consumers (retrieval, summary)
 * never read ingestion's tables.
 */
public record ChunkCreated(UUID chunkId, LectureId lectureId, int seq, long startMs, long endMs, String text) {
}
