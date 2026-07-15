package com.legalrag.api.embedding;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Selects exactly one {@link EmbeddingClient} bean based on
 * legalrag.embedding.mode (default: mock). The two conditions are
 * mutually exclusive so only one bean is ever registered.
 */
@Configuration
public class EmbeddingConfig {

	@Bean
	@ConditionalOnProperty(prefix = "legalrag.embedding", name = "mode", havingValue = "mock", matchIfMissing = true)
	public EmbeddingClient mockEmbeddingClient() {
		return new MockEmbeddingClient();
	}

	@Bean
	@ConditionalOnProperty(prefix = "legalrag.embedding", name = "mode", havingValue = "openai")
	public EmbeddingClient openAiEmbeddingClient(
			@Value("${legalrag.embedding.base-url}") String baseUrl,
			@Value("${legalrag.embedding.model}") String model) {
		return new OpenAiEmbeddingClient(baseUrl, model);
	}
}
