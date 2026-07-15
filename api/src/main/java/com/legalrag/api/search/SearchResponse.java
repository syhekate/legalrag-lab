package com.legalrag.api.search;

import java.util.List;

public record SearchResponse(String query, List<ArticleResult> results) {
}
