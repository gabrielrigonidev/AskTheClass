package com.asktheclass.retrieval;

import java.util.UUID;

/**
 * A search candidate: a stored chunk, or the recent speech scored as one virtual chunk.
 *
 * @param chunkId id of the stored chunk; null for recent speech
 * @param distance cosine distance to the question (0 = same direction)
 */
public record RetrievedChunk(UUID chunkId, Source source, long startMs, long endMs, String text, double distance) {

	public enum Source {

		/** A chunk that was closed and indexed. */
		STORED,

		/** What was said after the last indexed chunk, not yet a stored chunk. */
		RECENT

	}

}
