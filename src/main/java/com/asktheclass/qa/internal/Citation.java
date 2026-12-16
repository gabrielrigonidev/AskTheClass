package com.asktheclass.qa.internal;

import java.util.UUID;

import com.asktheclass.retrieval.RetrievedChunk;

/**
 * A span of the lecture an answer relies on.
 *
 * @param id the id the model cited, such as {@code C2}
 * @param source a stored chunk or recent speech
 * @param chunkId the chunk, or {@code null} for recent speech
 * @param startMs start of the span in the lecture
 * @param endMs end of the span in the lecture
 * @param timestamp {@code startMs} formatted as {@code hh:mm:ss}
 * @param link the lecture's source URL at that moment, or {@code null} without a source URL
 */
record Citation(String id, RetrievedChunk.Source source, UUID chunkId, long startMs, long endMs, String timestamp,
		String link) {
}
