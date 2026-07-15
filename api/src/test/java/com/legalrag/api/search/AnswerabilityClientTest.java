package com.legalrag.api.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

class AnswerabilityClientTest {

	private AnswerabilityClient client;

	@BeforeEach
	void setUp() {
		client = new AnswerabilityClient(mock(RestClient.class), new ObjectMapper(), "local");
	}

	@Test
	void parsesCleanJson() {
		assertThat(client.parseAnswerable("{\"answerable\": true}"))
				.isEqualTo(Optional.of(true));
	}

	@Test
	void parsesJsonInsideMarkdownCodeFence() {
		assertThat(client.parseAnswerable("""
				```json
				{"answerable": false}
				```
				"""))
				.isEqualTo(Optional.of(false));
	}

	@Test
	void rejectsGarbageResponse() {
		assertThat(client.parseAnswerable("판정할 수 없습니다"))
				.isEmpty();
	}

	@Test
	@SuppressWarnings({"rawtypes", "unchecked"})
	void returnsEmptyWhenRestClientTimesOut() {
		RestClient restClient = mock(RestClient.class);
		RestClient.RequestBodyUriSpec requestSpec = mock(RestClient.RequestBodyUriSpec.class);
		RestClient.ResponseSpec responseSpec = mock(RestClient.ResponseSpec.class);
		when(restClient.post()).thenReturn(requestSpec);
		when(requestSpec.uri("/v1/chat/completions")).thenReturn(requestSpec);
		when(requestSpec.body(any(Object.class))).thenReturn(requestSpec);
		when(requestSpec.retrieve()).thenReturn(responseSpec);
		when(responseSpec.body(any(Class.class))).thenThrow(new ResourceAccessException("timed out"));
		AnswerabilityClient timeoutClient = new AnswerabilityClient(restClient, new ObjectMapper(), "local");

		Optional<Boolean> result = timeoutClient.judge("질문", List.of(
				new AnswerabilityClient.ArticleEvidence("근로기준법", "2", "정의", "조문 내용")
		));

		assertThat(result).isEmpty();
	}
}
