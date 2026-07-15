package com.legalrag.api.embedding;

import java.util.List;
import java.util.Map;
import org.springframework.web.client.RestClient;

/**
 * Calls an OpenAI-compatible /v1/embeddings endpoint (e.g. a local bge-m3
 * server). {@code baseUrl} is always supplied via configuration
 * (legalrag.embedding.base-url) — never hard-coded, and never a private
 * network address in committed defaults.
 */
public class OpenAiEmbeddingClient implements EmbeddingClient {

	private final RestClient restClient;
	private final String model;

	public OpenAiEmbeddingClient(String baseUrl, String model) {
		this.restClient = RestClient.builder().baseUrl(baseUrl).build();
		this.model = model;
	}

	@Override
	public float[] embed(String text) {
		EmbeddingResponse response = restClient.post()
				.uri("/v1/embeddings")
				.body(new EmbeddingRequest(model, List.of(text)))
				.retrieve()
				.body(EmbeddingResponse.class);

		if (response == null || response.data() == null || response.data().isEmpty()) {
			throw new IllegalStateException("임베딩 서버 응답이 비어 있습니다");
		}

		List<Double> vector = response.data().get(0).embedding();
		float[] result = new float[vector.size()];
		for (int i = 0; i < vector.size(); i++) {
			result[i] = vector.get(i).floatValue();
		}
		return result;
	}

	private record EmbeddingRequest(String model, List<String> input) {
	}

	private record EmbeddingResponse(List<EmbeddingData> data) {
	}

	private record EmbeddingData(int index, List<Double> embedding) {
	}
}
