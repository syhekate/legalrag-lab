package com.legalrag.api.search;

public record ArticleResult(
		String lawName,
		String articleNo,
		String articleTitle,
		String snippet,
		String sourceUrl,
		double score
) {
}
