package com.asktheclass.retrieval;

import java.util.List;

/**
 * The best candidates, nearest first, and the question's embedding (kept with the question
 * for later analysis).
 */
public record SearchResult(List<RetrievedChunk> chunks, float[] questionEmbedding) {

	public SearchResult {
		chunks = List.copyOf(chunks);
	}

}
