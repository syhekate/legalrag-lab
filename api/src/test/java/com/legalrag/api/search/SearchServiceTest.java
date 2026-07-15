package com.legalrag.api.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.legalrag.api.embedding.EmbeddingClient;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SearchServiceTest {

	private EmbeddingClient embeddingClient;
	private ArticleRepository articleRepository;
	private SearchProperties searchProperties;
	private SearchService searchService;

	@BeforeEach
	void setUp() {
		embeddingClient = mock(EmbeddingClient.class);
		articleRepository = mock(ArticleRepository.class);
		searchProperties = new SearchProperties();
		searchService = new SearchService(embeddingClient, articleRepository, searchProperties);
	}

	@Test
	void defaultsToDenseAndFusesScoresWithConfiguredWeight() {
		assertThat(searchProperties.getMode()).isEqualTo(SearchProperties.Mode.DENSE);
		assertThat(searchProperties.getDenseWeight()).isEqualTo(0.7);
		assertThat(searchProperties.isHybrid()).isFalse();
		assertThat(searchProperties.fuseScores(0.6, 0.2)).isCloseTo(
				0.48, org.assertj.core.data.Offset.offset(0.000001));

		searchProperties.setMode(SearchProperties.Mode.HYBRID);
		assertThat(searchProperties.isHybrid()).isTrue();
	}

	@Test
	void hybridModeSelectsHybridQueryAndReturnsItsFusedScore() {
		float[] embedding = new float[]{0.1f, 0.2f};
		searchProperties.setMode(SearchProperties.Mode.HYBRID);
		when(embeddingClient.embed("따라와요")).thenReturn(embedding);
		when(articleRepository.searchHybrid(embedding, "따라와요", 3, 0.7)).thenReturn(List.of(
				new ScoredArticleRow("스토킹처벌법", "2", "정의", "따라다니거나", "https://example.com/2", 0.82)
		));

		SearchResponse response = searchService.search("따라와요", 3);

		assertThat(response.results()).singleElement().satisfies(result -> {
			assertThat(result.articleNo()).isEqualTo("2");
			assertThat(result.score()).isEqualTo(0.82);
		});
		verify(articleRepository).searchHybrid(embedding, "따라와요", 3, 0.7);
		verify(articleRepository, never()).searchByEmbedding(any(float[].class), anyInt());
	}

	@Test
	void denseModeKeepsExistingCosineDistancePath() {
		float[] embedding = new float[]{0.1f, 0.2f};
		when(embeddingClient.embed("근로자 정의")).thenReturn(embedding);
		when(articleRepository.searchByEmbedding(embedding, 5)).thenReturn(List.of(
				new ArticleRow("근로기준법", "2", "정의", "근로자란", "https://example.com/2", 0.25)
		));

		SearchResponse response = searchService.search("근로자 정의", null);

		assertThat(response.results()).singleElement()
				.extracting(ArticleResult::score)
				.isEqualTo(0.75);
		verify(articleRepository).searchByEmbedding(embedding, 5);
		verify(articleRepository, never()).searchHybrid(
				any(float[].class), anyString(), anyInt(), eq(0.7));
	}
}
