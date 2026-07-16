package com.legalrag.api.search;

import com.legalrag.api.embedding.EmbeddingClient;
import com.legalrag.api.search.AnswerabilityClient.ArticleEvidence;
import com.legalrag.api.search.AnswerabilityClient.Judgment;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class SearchService {

	static final int DEFAULT_TOP_K = 5;
	static final int MAX_TOP_K = 20;
	private static final int SNIPPET_MAX_LENGTH = 300;

	private final EmbeddingClient embeddingClient;
	private final ArticleRepository articleRepository;
	private final SearchProperties searchProperties;
	private final LlmProperties llmProperties;
	private final AnswerabilityClient answerabilityClient;

	public SearchService(
			EmbeddingClient embeddingClient,
			ArticleRepository articleRepository,
			SearchProperties searchProperties,
			LlmProperties llmProperties,
			AnswerabilityClient answerabilityClient) {
		this.embeddingClient = embeddingClient;
		this.articleRepository = articleRepository;
		this.searchProperties = searchProperties;
		this.llmProperties = llmProperties;
		this.answerabilityClient = answerabilityClient;
	}

	public SearchResponse search(String query, Integer requestedTopK) {
		int topK = resolveTopK(requestedTopK);
		float[] queryEmbedding = embeddingClient.embed(query);

		List<ArticleResult> results;
		List<ArticleEvidence> evidence;
		if (searchProperties.isHybrid()) {
			List<ScoredArticleRow> rows = articleRepository.searchHybrid(
					queryEmbedding, query, topK, searchProperties.getDenseWeight());
			results = rows.stream()
					.map(row -> new ArticleResult(
							row.lawName(),
							row.articleNo(),
							row.articleTitle(),
							truncate(row.content(), SNIPPET_MAX_LENGTH),
							row.sourceUrl(),
							row.score()
					))
					.toList();
			evidence = rows.stream()
					.map(row -> new ArticleEvidence(
							row.lawName(), row.articleNo(), row.articleTitle(), row.content()))
					.toList();
		} else {
			List<ArticleRow> rows = articleRepository.searchByEmbedding(queryEmbedding, topK);
			results = rows.stream()
					.map(row -> new ArticleResult(
							row.lawName(),
							row.articleNo(),
							row.articleTitle(),
							truncate(row.content(), SNIPPET_MAX_LENGTH),
							row.sourceUrl(),
							1.0 - row.cosineDistance()
					))
					.toList();
			evidence = rows.stream()
					.map(row -> new ArticleEvidence(
							row.lawName(), row.articleNo(), row.articleTitle(), row.content()))
					.toList();
		}

		Boolean answerable = null;
		String answer = null;
		if (llmProperties.isEnabled()) {
			if (results.isEmpty()) {
				answerable = false;
			} else {
				Optional<Judgment> judgment = answerabilityClient.judge(query, evidence);
				if (judgment.isPresent()) {
					answerable = judgment.get().answerable();
					if (answerable && judgment.get().answer() != null && !judgment.get().answer().isBlank()) {
						answer = judgment.get().answer();
					}
				}
			}
		}

		return new SearchResponse(query, results, answerable, answer);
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
