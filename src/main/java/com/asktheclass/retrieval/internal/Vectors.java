package com.asktheclass.retrieval.internal;

/**
 * Embedding vectors as pgvector values, and the cosine distance computed in Java for the
 * recent-speech candidate.
 */
public final class Vectors {

	private Vectors() {
	}

	/** The pgvector text form, {@code [0.1,0.2,...]}, to bind with {@code CAST(:x AS vector)}. */
	public static String toPgVector(float[] vector) {
		StringBuilder text = new StringBuilder(vector.length * 12).append('[');
		for (int i = 0; i < vector.length; i++) {
			if (i > 0) {
				text.append(',');
			}
			text.append(vector[i]);
		}
		return text.append(']').toString();
	}

	/**
	 * Cosine distance, as pgvector's {@code <=>}: 0 for the same direction, 1 for
	 * orthogonal vectors. A zero vector has no direction and is at distance 1 from anything.
	 */
	public static double cosineDistance(float[] a, float[] b) {
		if (a.length != b.length) {
			throw new IllegalArgumentException("Vectors of different sizes: " + a.length + " and " + b.length);
		}
		double dot = 0;
		double normA = 0;
		double normB = 0;
		for (int i = 0; i < a.length; i++) {
			dot += (double) a[i] * b[i];
			normA += (double) a[i] * a[i];
			normB += (double) b[i] * b[i];
		}
		if (normA == 0 || normB == 0) {
			return 1;
		}
		return 1 - dot / (Math.sqrt(normA) * Math.sqrt(normB));
	}

}
