package com.asktheclass;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.embedding.EmbeddingResponseMetadata;

/**
 * Deterministic embedding stub for tests: each content word is hashed into one dimension
 * (feature hashing) and the vector is normalized. Texts that share words end up close and
 * texts that share none sit at a cosine distance of about 1, which is enough to test
 * retrieval without calling a model.
 */
public class WordHashingEmbeddingModel implements EmbeddingModel {

	public static final String MODEL = "word-hashing-stub";

	private static final Set<String> STOP_WORDS = Set.of("a", "an", "the", "is", "are", "was", "were", "be", "to",
			"of", "and", "or", "in", "on", "at", "for", "with", "by", "it", "its", "this", "that", "these", "those",
			"we", "you", "they", "what", "how", "why", "does", "do", "did", "can", "will", "so", "as", "from", "each",
			"every", "then", "there", "here", "not", "no", "about", "into", "our", "your", "their", "has", "have",
			"had", "which", "who", "when", "where");

	private final int dimensions;

	public WordHashingEmbeddingModel(int dimensions) {
		this.dimensions = dimensions;
	}

	@Override
	public EmbeddingResponse call(EmbeddingRequest request) {
		List<Embedding> embeddings = new ArrayList<>();
		List<String> texts = request.getInstructions();
		for (int i = 0; i < texts.size(); i++) {
			embeddings.add(new Embedding(vectorOf(texts.get(i)), i));
		}
		EmbeddingResponseMetadata metadata = new EmbeddingResponseMetadata();
		metadata.setModel(MODEL);
		return new EmbeddingResponse(embeddings, metadata);
	}

	@Override
	public float[] embed(Document document) {
		return vectorOf(document.getText());
	}

	@Override
	public int dimensions() {
		return dimensions;
	}

	private float[] vectorOf(String text) {
		float[] vector = new float[dimensions];
		for (String token : text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
			if (token.length() < 2 || STOP_WORDS.contains(token)) {
				continue;
			}
			// Light stemming, so "tokens" and "token" share a dimension.
			String word = (token.length() > 3 && token.endsWith("s")) ? token.substring(0, token.length() - 1) : token;
			int sign = (((word + "#").hashCode() & 1) == 0) ? 1 : -1;
			vector[Math.floorMod(word.hashCode(), dimensions)] += sign;
		}
		double norm = 0;
		for (float value : vector) {
			norm += value * value;
		}
		if (norm > 0) {
			float scale = (float) (1 / Math.sqrt(norm));
			for (int i = 0; i < vector.length; i++) {
				vector[i] *= scale;
			}
		}
		return vector;
	}

}
