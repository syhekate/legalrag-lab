package com.legalrag.api.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.legalrag.api.embedding.MockEmbeddingClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Requires a real Postgres/pgvector instance reachable via DB_URL (see
 * docker-compose.yml). Skipped automatically when DB_URL is unset, e.g. in
 * `scripts/gradle.sh test` without the db container up.
 *
 * Run explicitly with the db up:
 *   docker compose up -d db
 *   DB_URL=jdbc:postgresql://localhost:5432/legalrag DB_USER=legalrag DB_PASSWORD=legalrag \
 *     scripts/gradle.sh test --tests "*SearchIntegrationTest"
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "DB_URL", matches = ".+")
class SearchIntegrationTest {

	private static final String TEST_MST = "test-mst-integration-0001";

	@LocalServerPort
	private int port;

	@Autowired
	private TestRestTemplate restTemplate;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private SearchProperties searchProperties;

	private long lawId;

	@BeforeEach
	void seedData() {
		cleanup();
		searchProperties.setMode(SearchProperties.Mode.DENSE);
		searchProperties.setDenseWeight(0.7);

		lawId = jdbcTemplate.queryForObject(
				"INSERT INTO law (law_name, mst, promulgation_no, effective_date, source_url) " +
						"VALUES (?, ?, ?, ?::date, ?) RETURNING id",
				Long.class,
				"근로기준법(통합테스트)", TEST_MST, "0", "2025-01-01", "https://www.law.go.kr/법령/근로기준법"
		);

		insertArticle("1", "목적", "이 법은 헌법에 따라 근로조건의 기준을 정한다.");
		insertArticle("2", "정의", "이 법에서 근로자란 임금을 목적으로 근로를 제공하는 사람을 말한다.");
		insertArticle("3", "근로조건의 기준", "이 법에서 정하는 근로조건은 최저기준이다.");
	}

	@AfterEach
	void cleanup() {
		jdbcTemplate.update("DELETE FROM article WHERE law_id IN (SELECT id FROM law WHERE mst = ?)", TEST_MST);
		jdbcTemplate.update("DELETE FROM law WHERE mst = ?", TEST_MST);
	}

	private void insertArticle(String articleNo, String title, String content) {
		insertArticle(articleNo, title, content, MockEmbeddingClient.mockEmbed(content));
	}

	private void insertArticle(String articleNo, String title, String content, float[] embedding) {
		jdbcTemplate.update(
				"INSERT INTO article (law_id, article_no, article_title, content, source_url, embedding) " +
						"VALUES (?, ?, ?, ?, ?, ?::vector)",
				lawId, articleNo, title, content,
				"https://www.law.go.kr/법령/근로기준법/제" + articleNo + "조",
				toVectorLiteral(embedding)
		);
	}

	private static String toVectorLiteral(float[] vector) {
		StringBuilder sb = new StringBuilder();
		sb.append('[');
		for (int i = 0; i < vector.length; i++) {
			if (i > 0) sb.append(',');
			sb.append(vector[i]);
		}
		sb.append(']');
		return sb.toString();
	}

	private static float[] withCosineSimilarity(float[] vector, double targetSimilarity) {
		double norm = 0.0;
		for (float value : vector) {
			norm += value * value;
		}
		norm = Math.sqrt(norm);

		double[] unit = new double[vector.length];
		int basisIndex = 0;
		for (int i = 0; i < vector.length; i++) {
			unit[i] = vector[i] / norm;
			if (Math.abs(unit[i]) < Math.abs(unit[basisIndex])) {
				basisIndex = i;
			}
		}

		double projection = unit[basisIndex];
		double orthogonalNorm = Math.sqrt(1.0 - projection * projection);
		double orthogonalWeight = Math.sqrt(1.0 - targetSimilarity * targetSimilarity);
		float[] result = new float[vector.length];
		for (int i = 0; i < vector.length; i++) {
			double basisValue = i == basisIndex ? 1.0 : 0.0;
			double orthogonal = (basisValue - projection * unit[i]) / orthogonalNorm;
			result[i] = (float) (targetSimilarity * unit[i] + orthogonalWeight * orthogonal);
		}
		return result;
	}

	private static double cosineSimilarity(float[] left, float[] right) {
		double dot = 0.0;
		double leftNorm = 0.0;
		double rightNorm = 0.0;
		for (int i = 0; i < left.length; i++) {
			dot += left[i] * right[i];
			leftNorm += left[i] * left[i];
			rightNorm += right[i] * right[i];
		}
		return dot / Math.sqrt(leftNorm * rightNorm);
	}

	@Test
	void exactTextQueryReturnsItsOwnArticleFirstWithScoreNearOne() {
		String exactText = "이 법에서 근로자란 임금을 목적으로 근로를 제공하는 사람을 말한다.";
		SearchRequest request = new SearchRequest(exactText, 5);

		SearchResponse response = restTemplate.postForObject(
				"http://localhost:" + port + "/api/search", request, SearchResponse.class);

		assertThat(response).isNotNull();
		assertThat(response.results()).isNotEmpty();
		ArticleResult top = response.results().get(0);
		assertThat(top.articleNo()).isEqualTo("2");
		assertThat(top.score()).isCloseTo(1.0, org.assertj.core.data.Offset.offset(0.001));
	}

	@Test
	void hybridModeLetsExactKeywordMatchBeatHigherCosineArticle() {
		String query = "따라와요";
		float[] queryEmbedding = MockEmbeddingClient.mockEmbed(query);
		float[] keywordEmbedding = withCosineSimilarity(queryEmbedding, 0.95);
		insertArticle("4", "스토킹 행위", query, keywordEmbedding);
		insertArticle("5", "임금 지급", "임금 체불 조항입니다.", queryEmbedding);
		assertThat(cosineSimilarity(keywordEmbedding, queryEmbedding))
				.isLessThan(cosineSimilarity(queryEmbedding, queryEmbedding));

		SearchRequest request = new SearchRequest(query, 5);
		SearchResponse denseResponse = restTemplate.postForObject(
				"http://localhost:" + port + "/api/search", request, SearchResponse.class);
		assertThat(denseResponse).isNotNull();
		assertThat(denseResponse.results().get(0).articleNo()).isEqualTo("5");

		searchProperties.setMode(SearchProperties.Mode.HYBRID);

		SearchResponse response = restTemplate.postForObject(
				"http://localhost:" + port + "/api/search", request, SearchResponse.class);

		assertThat(response).isNotNull();
		assertThat(response.results()).isNotEmpty();
		ArticleResult top = response.results().get(0);
		assertThat(top.articleNo()).isEqualTo("4");
		assertThat(top.score()).isCloseTo(0.965, org.assertj.core.data.Offset.offset(0.001));
	}
}
