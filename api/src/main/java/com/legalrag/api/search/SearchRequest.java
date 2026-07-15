package com.legalrag.api.search;

/**
 * POST /api/search request body. {@code topK} is optional (default 5,
 * capped at 20 by {@link SearchService}); a blank {@code query} is
 * rejected with 400 by {@link SearchController}.
 */
public record SearchRequest(String query, Integer topK) {
}
