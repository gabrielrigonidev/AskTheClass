package com.asktheclass.retrieval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.asktheclass.retrieval.internal.ChunkEmbeddingRepository;
import com.asktheclass.retrieval.internal.Vectors;
import com.asktheclass.shared.AskTheClassProperties;
import com.asktheclass.shared.LectureId;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;

/**
 * Public API of the retrieval module: semantic search over what a lecture has already said.
 * <p>
 * This is where the core rule is enforced: a search only sees chunks that ended by the
 * position the question was asked at, so an answer can never use something the lecturer
 * has not said yet.
 * <p>
 * No method opens a transaction: each one runs a single statement, and {@link #search}
 * calls the embedding model, which must not hold a database connection while it waits.
 */
@Service
public class ChunkSearch {

	private final EmbeddingModel embeddingModel;

	private final ChunkEmbeddingRepository embeddings;

	private final double maxDistance;

	ChunkSearch(EmbeddingModel embeddingModel, ChunkEmbeddingRepository embeddings, AskTheClassProperties properties) {
		this.embeddingModel = embeddingModel;
		this.embeddings = embeddings;
		this.maxDistance = properties.retrieval().maxDistance();
	}

	/**
	 * End of the latest indexed chunk of the lecture that ended by {@code upToMs}, or 0 when
	 * there is none. What was said between it and {@code upToMs} is recent speech.
	 */
	public long indexedUpToMs(LectureId lectureId, long upToMs) {
		return embeddings.indexedUpToMs(lectureId, upToMs);
	}

	/**
	 * Embeds the question and the recent speech in one call, compares the question with
	 * every indexed chunk of the lecture that ended by {@code upToMs} (exact search, ADR
	 * 0009), scores the recent speech as one more candidate, drops the candidates farther
	 * than {@code asktheclass.retrieval.max-distance} and returns the nearest {@code k}.
	 */
	public SearchResult search(SearchRequest request) {
		RecentSpeech recent = request.recentSpeech();
		List<String> texts = (recent != null) ? List.of(request.question(), recent.text())
				: List.of(request.question());
		List<float[]> vectors = embeddingModel.embed(texts);
		float[] question = vectors.getFirst();

		List<RetrievedChunk> candidates = new ArrayList<>(
				embeddings.nearest(request.lectureId(), request.upToMs(), question, request.k()));
		if (recent != null) {
			candidates.add(new RetrievedChunk(null, RetrievedChunk.Source.RECENT, recent.startMs(), recent.endMs(),
					recent.text(), Vectors.cosineDistance(question, vectors.get(1))));
		}
		List<RetrievedChunk> nearest = candidates.stream()
			.filter(candidate -> candidate.distance() <= maxDistance)
			.sorted(Comparator.comparingDouble(RetrievedChunk::distance))
			.limit(request.k())
			.toList();
		return new SearchResult(nearest, question);
	}

}
