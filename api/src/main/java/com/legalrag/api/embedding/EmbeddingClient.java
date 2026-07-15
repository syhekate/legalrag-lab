package com.legalrag.api.embedding;

/**
 * Produces a fixed-length (1024-dim) embedding vector for a piece of text.
 * Implementations: {@link MockEmbeddingClient} (deterministic, no semantic
 * meaning — plumbing only) and {@link OpenAiEmbeddingClient} (real model
 * via an OpenAI-compatible /v1/embeddings endpoint).
 */
public interface EmbeddingClient {

	int DIMENSION = 1024;

	float[] embed(String text);
}
