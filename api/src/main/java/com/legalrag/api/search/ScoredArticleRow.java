package com.legalrag.api.search;

/** Raw row shape returned by {@link ArticleRepository#searchHybrid}. */
record ScoredArticleRow(
		String lawName,
		String articleNo,
		String articleTitle,
		String content,
		String sourceUrl,
		double score
) {
}
