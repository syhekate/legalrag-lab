package com.legalrag.api.search;

import com.legalrag.api.embedding.EmbeddingClient;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class SearchService {

	static final int DEFAULT_TOP_K = 5;
	static final int MAX_TOP_K = 20;
	private static final int SNIPPET_MAX_LENGTH = 300;

	private final EmbeddingClient embeddingClient;
	private final ArticleRepository articleRepository;
	private final SearchProperties searchProperties;

	public SearchService(
			EmbeddingClient embeddingClient,
			ArticleRepository articleRepository,
			SearchProperties searchProperties) {
		this.embeddingClient = embeddingClient;
		this.articleRepository = articleRepository;
		this.searchProperties = searchProperties;
	}

	public SearchResponse search(String query, Integer requestedTopK) {
		int topK = resolveTopK(requestedTopK);
		float[] queryEmbedding = embeddingClient.embed(query);

		List<ArticleResult> results;
		if (searchProperties.isHybrid()) {
			results = articleRepository.searchHybrid(
					queryEmbedding, query, topK, searchProperties.getDenseWeight()).stream()
					.map(row -> new ArticleResult(
							row.lawName(),
							row.articleNo(),
							row.articleTitle(),
							truncate(row.content(), SNIPPET_MAX_LENGTH),
							row.sourceUrl(),
							row.score()
					))
					.toList();
		} else {
			results = articleRepository.searchByEmbedding(queryEmbedding, topK).stream()
					.map(row -> new ArticleResult(
							row.lawName(),
							row.articleNo(),
							row.articleTitle(),
							truncate(row.content(), SNIPPET_MAX_LENGTH),
							row.sourceUrl(),
							1.0 - row.cosineDistance()
					))
					.toList();
		}

		return new SearchResponse(query, results);
	}

	static int resolveTopK(Integer requested) {
		if (requested == null) {
			return DEFAULT_TOP_K;
		}
		return Math.min(Math.max(requested, 1), MAX_TOP_K);
	}

	private static String truncate(String content, int maxLength) {
		if (content == null || content.length() <= maxLength) {
			return content;
		}
		return content.substring(0, maxLength) + "...";
	}
}
