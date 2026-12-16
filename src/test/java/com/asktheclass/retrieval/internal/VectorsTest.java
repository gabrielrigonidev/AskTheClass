package com.asktheclass.retrieval.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class VectorsTest {

	@Test
	void writesThePgvectorTextForm() {
		assertThat(Vectors.toPgVector(new float[] { 0.5f, -1f, 0f })).isEqualTo("[0.5,-1.0,0.0]");
	}

	@Test
	void cosineDistanceMatchesPgvector() {
		float[] x = { 1, 0 };

		assertThat(Vectors.cosineDistance(x, new float[] { 2, 0 })).isCloseTo(0, within(1e-9));
		assertThat(Vectors.cosineDistance(x, new float[] { 0, 3 })).isCloseTo(1, within(1e-9));
		assertThat(Vectors.cosineDistance(x, new float[] { -1, 0 })).isCloseTo(2, within(1e-9));
	}

	@Test
	void aZeroVectorIsUnrelatedToAnything() {
		assertThat(Vectors.cosineDistance(new float[] { 0, 0 }, new float[] { 1, 0 })).isEqualTo(1);
	}

}
