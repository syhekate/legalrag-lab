package com.legalrag.api.search;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SearchController.class)
class SearchControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockBean
	private SearchService searchService;

	@Test
	void validQueryReturnsResultsShape() throws Exception {
		ArticleResult result = new ArticleResult(
				"근로기준법", "2", "정의", "제2조(정의) 이 법에서 사용하는...",
				"https://www.law.go.kr/법령/근로기준법/제2조", 0.98
		);
		when(searchService.search(eq("근로자 정의"), any())).thenReturn(
				new SearchResponse(
						"근로자 정의",
						List.of(result),
						true,
						"근로기준법 제2조는 근로자를 임금을 목적으로 근로를 제공하는 사람으로 정의합니다.")
		);

		mockMvc.perform(post("/api/search")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"query\":\"근로자 정의\",\"topK\":5}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.query").value("근로자 정의"))
				.andExpect(jsonPath("$.results", hasSize(1)))
				.andExpect(jsonPath("$.results[0].lawName").value("근로기준법"))
				.andExpect(jsonPath("$.results[0].articleNo").value("2"))
				.andExpect(jsonPath("$.results[0].score").value(0.98))
				.andExpect(jsonPath("$.answerable").value(true))
				.andExpect(jsonPath("$.answer").value(
						"근로기준법 제2조는 근로자를 임금을 목적으로 근로를 제공하는 사람으로 정의합니다."));
	}

	@Test
	void blankQueryReturns400() throws Exception {
		mockMvc.perform(post("/api/search")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"query\":\"   \"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void missingQueryReturns400() throws Exception {
		mockMvc.perform(post("/api/search")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void topKOmittedIsPassedAsNullToService() throws Exception {
		when(searchService.search(eq("휴가"), eq(null))).thenReturn(new SearchResponse("휴가", List.of()));

		mockMvc.perform(post("/api/search")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"query\":\"휴가\"}"))
				.andExpect(status().isOk());

		verify(searchService).search(eq("휴가"), eq(null));
	}
}
