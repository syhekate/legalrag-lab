package com.legalrag.api.search;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ArticleRepository {

	private static final String SEARCH_SQL = """
			SELECT l.law_name AS law_name,
			       a.article_no AS article_no,
			       a.article_title AS article_title,
			       a.content AS content,
			       a.source_url AS source_url,
			       a.embedding <=> ?::vector AS cosine_distance
			FROM article a
			JOIN law l ON l.id = a.law_id
			ORDER BY a.embedding <=> ?::vector
			LIMIT ?
			""";

	private static final String HYBRID_SEARCH_SQL = """
			SELECT l.law_name AS law_name,
			       a.article_no AS article_no,
			       a.article_title AS article_title,
			       a.content AS content,
			       a.source_url AS source_url,
			       ? * (1 - (a.embedding <=> ?::vector))
			           + (1 - ?) * similarity(a.content, ?) AS score
			FROM article a
			JOIN law l ON l.id = a.law_id
			ORDER BY score DESC
			LIMIT ?
			""";

	private final JdbcTemplate jdbcTemplate;

	public ArticleRepository(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public List<ArticleRow> searchByEmbedding(float[] queryEmbedding, int limit) {
		String literal = toVectorLiteral(queryEmbedding);
		return jdbcTemplate.query(
				SEARCH_SQL,
				(rs, rowNum) -> new ArticleRow(
						rs.getString("law_name"),
						rs.getString("article_no"),
						rs.getString("article_title"),
						rs.getString("content"),
						rs.getString("source_url"),
						rs.getDouble("cosine_distance")
				),
				literal, literal, limit
		);
	}

	public List<ScoredArticleRow> searchHybrid(
			float[] queryEmbedding, String queryText, int limit, double denseWeight) {
		String literal = toVectorLiteral(queryEmbedding);
		return jdbcTemplate.query(
				HYBRID_SEARCH_SQL,
				(rs, rowNum) -> new ScoredArticleRow(
						rs.getString("law_name"),
						rs.getString("article_no"),
						rs.getString("article_title"),
						rs.getString("content"),
						rs.getString("source_url"),
						rs.getDouble("score")
				),
				denseWeight, literal, denseWeight, queryText, limit
		);
	}

	/** Encodes a float[] as a pgvector literal: '[0.1,0.2,...]' */
	private static String toVectorLiteral(float[] vector) {
		StringBuilder sb = new StringBuilder(vector.length * 10);
		sb.append('[');
		for (int i = 0; i < vector.length; i++) {
			if (i > 0) {
				sb.append(',');
			}
			sb.append(vector[i]);
		}
		sb.append(']');
		return sb.toString();
	}
}
