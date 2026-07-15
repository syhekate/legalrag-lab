package com.legalrag.api.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class MockEmbeddingClientTest {

	private final MockEmbeddingClient client = new MockEmbeddingClient();

	@Test
	void embedProducesExpectedDimension() {
		float[] v = client.embed("근로기준법");
		assertThat(v).hasSize(EmbeddingClient.DIMENSION);
	}

	@Test
	void embedIsUnitNorm() {
		float[] v = client.embed("제2조(정의)");
		double normSquared = 0.0;
		for (float f : v) {
			normSquared += (double) f * f;
		}
		assertThat(Math.sqrt(normSquared)).isCloseTo(1.0, within(1e-6));
	}

	@Test
	void embedIsDeterministic() {
		float[] v1 = client.embed("동일한 텍스트");
		float[] v2 = client.embed("동일한 텍스트");
		assertThat(v1).isEqualTo(v2);
	}

	@Test
	void embedIsCaseAndWhitespaceInsensitive() {
		float[] v1 = client.embed("Worker");
		float[] v2 = client.embed("  worker  ");
		assertThat(v1).isEqualTo(v2);
	}

	@Test
	void differentTextProducesDifferentVector() {
		float[] v1 = client.embed("근로자");
		float[] v2 = client.embed("사용자");
		assertThat(v1).isNotEqualTo(v2);
	}

	@Test
	void identicalTextHasCosineSimilarityOne() {
		float[] v1 = client.embed("근로계약");
		float[] v2 = client.embed("근로계약");
		double cosine = 0.0;
		for (int i = 0; i < v1.length; i++) {
			cosine += (double) v1[i] * v2[i];
		}
		assertThat(cosine).isCloseTo(1.0, within(1e-9));
	}

	/**
	 * Cross-language contract pin: computed once from the Python
	 * implementation (ingestion/legalrag_ingest/embedding.py:mock_embed_one)
	 * for the exact string "근로자", and hard-coded on both sides. If either
	 * implementation drifts, this test (or its Python twin,
	 * test_embedding.py::test_golden_value_geunloja) fails.
	 */
	@Test
	void goldenValueMatchesPythonImplementation() {
		float[] v = client.embed("근로자");
		assertThat(v[0]).isCloseTo(0.02538927418374395f, within(1e-6f));
		assertThat(v[1]).isCloseTo(-0.006887523249490849f, within(1e-6f));
		assertThat(v[2]).isCloseTo(0.04218073161730256f, within(1e-6f));
	}
}
