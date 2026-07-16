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
import com.legalrag.api.search.AnswerabilityClient.Judgment;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SearchServiceTest {

	private EmbeddingClient embeddingClient;
	private ArticleRepository articleRepository;
	private SearchProperties searchProperties;
	private LlmProperties llmProperties;
	private AnswerabilityClient answerabilityClient;
	private SearchService searchService;

	@BeforeEach
	void setUp() {
		embeddingClient = mock(EmbeddingClient.class);
		articleRepository = mock(ArticleRepository.class);
		searchProperties = new SearchProperties();
		llmProperties = new LlmProperties();
		answerabilityClient = mock(AnswerabilityClient.class);
		searchService = new SearchService(
				embeddingClient, articleRepository, searchProperties, llmProperties, answerabilityClient);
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
		assertThat(response.answerable()).isNull();
		assertThat(response.answer()).isNull();
		verify(articleRepository).searchHybrid(embedding, "따라와요", 3, 0.7);
		verify(articleRepository, never()).searchByEmbedding(any(float[].class), anyInt());
		verify(answerabilityClient, never()).judge(anyString(), any());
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

	@Test
	void disabledGateOmitsAnswerableAndDoesNotCallClient() {
		float[] embedding = new float[]{0.1f, 0.2f};
		when(embeddingClient.embed("근로자 정의")).thenReturn(embedding);
		when(articleRepository.searchByEmbedding(embedding, 5)).thenReturn(List.of(
				new ArticleRow(
						"근로기준법", "2", "정의", "근로자란 임금을 목적으로 근로를 제공하는 사람이다.",
						"https://example.com/2", 0.1)
		));

		SearchResponse response = searchService.search("근로자 정의", 5);

		assertThat(response.answerable()).isNull();
		assertThat(response.answer()).isNull();
		verify(answerabilityClient, never()).judge(anyString(), any());
	}

	@Test
	void enabledGatePropagatesAnswerWhenAnswerableIsTrue() {
		float[] embedding = new float[]{0.1f, 0.2f};
		llmProperties.setEnabled(true);
		when(embeddingClient.embed("근로자 정의")).thenReturn(embedding);
		when(articleRepository.searchByEmbedding(embedding, 5)).thenReturn(List.of(
				new ArticleRow(
						"근로기준법", "2", "정의", "근로자는 임금을 목적으로 근로를 제공하는 사람이다.",
						"https://example.com/2", 0.1)
		));
		when(answerabilityClient.judge(eq("근로자 정의"), any())).thenReturn(Optional.of(
				new Judgment(true, "근로기준법 제2조는 근로자를 임금을 목적으로 근로를 제공하는 사람으로 정의합니다.")));

		SearchResponse response = searchService.search("근로자 정의", 5);

		assertThat(response.answerable()).isTrue();
		assertThat(response.answer()).isEqualTo(
				"근로기준법 제2조는 근로자를 임금을 목적으로 근로를 제공하는 사람으로 정의합니다.");
		verify(answerabilityClient).judge(eq("근로자 정의"), any());
	}

	@Test
	void enabledGateDropsAnswerWhenAnswerableIsFalse() {
		float[] embedding = new float[]{0.1f, 0.2f};
		llmProperties.setEnabled(true);
		when(embeddingClient.embed("직접 근거 없음")).thenReturn(embedding);
		when(articleRepository.searchByEmbedding(embedding, 5)).thenReturn(List.of(
				new ArticleRow(
						"근로기준법", "2", "정의", "근로자의 정의 조문이다.",
						"https://example.com/2", 0.1)
		));
		when(answerabilityClient.judge(eq("직접 근거 없음"), any())).thenReturn(Optional.of(
				new Judgment(false, "전달되면 안 되는 답변")));

		SearchResponse response = searchService.search("직접 근거 없음", 5);

		assertThat(response.answerable()).isFalse();
		assertThat(response.answer()).isNull();
	}

	@Test
	void enabledGateMarksEmptyResultsUnanswerableWithoutClientCall() {
		float[] embedding = new float[]{0.1f, 0.2f};
		llmProperties.setEnabled(true);
		when(embeddingClient.embed("검색 결과 없음")).thenReturn(embedding);
		when(articleRepository.searchByEmbedding(embedding, 5)).thenReturn(List.of());

		SearchResponse response = searchService.search("검색 결과 없음", null);

		assertThat(response.answerable()).isFalse();
		assertThat(response.answer()).isNull();
		verify(answerabilityClient, never()).judge(anyString(), any());
	}
}
