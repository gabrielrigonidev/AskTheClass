package com.asktheclass.retrieval.internal;

import java.util.List;

import com.asktheclass.ingestion.ChunkCreated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;

/**
 * Embeds every new chunk. Runs asynchronously after the ingestion transaction commits, so
 * a slow embedding call never delays the lecture; an event delivered twice is ignored.
 */
@Component
class ChunkIndexer {

	private static final Logger log = LoggerFactory.getLogger(ChunkIndexer.class);

	private final EmbeddingModel embeddingModel;

	private final ChunkEmbeddingRepository embeddings;

	ChunkIndexer(EmbeddingModel embeddingModel, ChunkEmbeddingRepository embeddings) {
		this.embeddingModel = embeddingModel;
		this.embeddings = embeddings;
	}

	/**
	 * Runs with no transaction: the check and the insert are single statements, and no
	 * connection is held while the embedding model is called.
	 */
	@ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
	void on(ChunkCreated chunk) {
		if (embeddings.exists(chunk.chunkId())) {
			log.debug("Chunk {} is already indexed", chunk.chunkId());
			return;
		}
		EmbeddingResponse response = embeddingModel.embedForResponse(List.of(chunk.text()));
		embeddings.insert(chunk, response.getResult().getOutput(), modelOf(response));
	}

	private static String modelOf(EmbeddingResponse response) {
		String model = (response.getMetadata() != null) ? response.getMetadata().getModel() : null;
		return (model != null && !model.isBlank()) ? model : "unknown";
	}

}
