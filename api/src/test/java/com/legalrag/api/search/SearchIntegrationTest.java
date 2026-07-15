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

	private long lawId;

	@BeforeEach
	void seedData() {
		cleanup();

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
		float[] embedding = MockEmbeddingClient.mockEmbed(content);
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
}
