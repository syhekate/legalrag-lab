package com.legalrag.api.search;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SearchResponse(String query, List<ArticleResult> results, Boolean answerable) {

	public SearchResponse(String query, List<ArticleResult> results) {
		this(query, results, null);
	}
}
