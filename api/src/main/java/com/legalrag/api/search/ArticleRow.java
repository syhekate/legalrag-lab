package com.legalrag.api.search;

/** Raw row shape returned by {@link ArticleRepository#searchByEmbedding}. */
record ArticleRow(
		String lawName,
		String articleNo,
		String articleTitle,
		String content,
		String sourceUrl,
		double cosineDistance
) {
}
