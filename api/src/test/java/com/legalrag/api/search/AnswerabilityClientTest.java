package com.legalrag.api.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.legalrag.api.search.AnswerabilityClient.Judgment;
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
		client = new AnswerabilityClient(mock(RestClient.class), new ObjectMapper(), "local", 500);
	}

	@Test
	void parsesCleanJsonWithAnswer() {
		assertThat(client.parseJudgment("""
				{"answerable": true, "answer": "근로기준법 제2조는 근로자를 임금을 목적으로 근로를 제공하는 사람으로 정의합니다. 해당 조문의 정의를 확인할 수 있습니다."}
				"""))
				.isEqualTo(Optional.of(new Judgment(
						true,
						"근로기준법 제2조는 근로자를 임금을 목적으로 근로를 제공하는 사람으로 정의합니다. 해당 조문의 정의를 확인할 수 있습니다.")));
	}

	@Test
	void keepsAnswerableWhenAnswerIsMissing() {
		assertThat(client.parseJudgment("{\"answerable\": true}"))
				.isEqualTo(Optional.of(new Judgment(true, null)));
	}

	@Test
	void keepsAnswerableWhenAnswerIsEmpty() {
		assertThat(client.parseJudgment("{\"answerable\": true, \"answer\": \"   \"}"))
				.isEqualTo(Optional.of(new Judgment(true, null)));
	}

	@Test
	void truncatesLongAnswerAtSentenceBoundary() {
		AnswerabilityClient shortAnswerClient = new AnswerabilityClient(
				mock(RestClient.class), new ObjectMapper(), "local", 15);

		assertThat(shortAnswerClient.parseJudgment("""
				{"answerable": true, "answer": "첫 문장입니다. 두 번째 문장은 제한을 넘습니다."}
				"""))
				.isEqualTo(Optional.of(new Judgment(true, "첫 문장입니다.")));
	}

	@Test
	void parsesJsonInsideMarkdownCodeFence() {
		assertThat(client.parseJudgment("""
				```json
				{"answerable": true, "answer": "근로기준법 제43조는 임금을 직접 전액 지급하도록 정합니다. 또한 근로기준법 제43조는 매월 1회 이상 일정한 날짜에 지급하도록 정합니다."}
				```
				"""))
				.isEqualTo(Optional.of(new Judgment(
						true,
						"근로기준법 제43조는 임금을 직접 전액 지급하도록 정합니다. 또한 근로기준법 제43조는 매월 1회 이상 일정한 날짜에 지급하도록 정합니다.")));
	}

	@Test
	void rejectsGarbageResponse() {
		assertThat(client.parseJudgment("판정할 수 없습니다"))
				.isEmpty();
	}

	@Test
	void dropsAnswerWhenAnswerableIsFalse() {
		assertThat(client.parseJudgment("""
				{"answerable": false, "answer": "이 답변은 전달되면 안 됩니다."}
				"""))
				.isEqualTo(Optional.of(new Judgment(false, null)));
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
		AnswerabilityClient timeoutClient = new AnswerabilityClient(restClient, new ObjectMapper(), "local", 500);

		Optional<Judgment> result = timeoutClient.judge("질문", List.of(
				new AnswerabilityClient.ArticleEvidence("근로기준법", "2", "정의", "조문 내용")
		));

		assertThat(result).isEmpty();
	}
}
