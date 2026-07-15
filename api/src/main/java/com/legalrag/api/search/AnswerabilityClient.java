package com.legalrag.api.search;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class AnswerabilityClient {

	static final String SYSTEM_PROMPT = """
			당신은 법률 검색 결과의 답변 가능성을 판정하는 엄격한 심사자입니다.
			사용자 질문과 검색된 상위 법령 조문을 검토하세요.
			최소 한 개의 조문에 질문에 답하는 직접적인 근거가 포함된 경우에만 answerable을 true로 판정하세요.
			질문과 주제가 관련되어 있어도 직접적인 답변 근거가 없으면 false로 판정하세요.
			오직 다음 형식의 JSON만 응답하세요: {"answerable": true|false}
			""".strip();

	private static final Logger log = LoggerFactory.getLogger(AnswerabilityClient.class);
	private static final int MAX_ARTICLES = 5;
	private static final int CONTENT_MAX_LENGTH = 800;

	private final RestClient restClient;
	private final ObjectMapper objectMapper;
	private final String model;

	@Autowired
	public AnswerabilityClient(LlmProperties properties, ObjectMapper objectMapper) {
		this(createRestClient(properties), objectMapper, properties.getModel());
	}

	AnswerabilityClient(RestClient restClient, ObjectMapper objectMapper, String model) {
		this.restClient = restClient;
		this.objectMapper = objectMapper;
		this.model = model;
	}

	public Optional<Boolean> judge(String question, List<ArticleEvidence> articles) {
		try {
			ChatCompletionResponse response = restClient.post()
					.uri("/v1/chat/completions")
					.body(new ChatCompletionRequest(
							model,
							0,
							List.of(
									new ChatMessage("system", SYSTEM_PROMPT),
									new ChatMessage("user", buildUserPrompt(question, articles))
							)))
					.retrieve()
					.body(ChatCompletionResponse.class);

			String content = responseContent(response);
			Optional<Boolean> answerable = parseAnswerable(content);
			if (answerable.isEmpty()) {
				log.warn("LLM answerability response could not be parsed");
			}
			return answerable;
		} catch (RuntimeException ex) {
			log.warn("LLM answerability request failed; continuing without a judgment", ex);
			return Optional.empty();
		}
	}

	Optional<Boolean> parseAnswerable(String content) {
		if (content == null) {
			return Optional.empty();
		}

		String json = extractFirstJsonObject(content);
		if (json == null) {
			return Optional.empty();
		}

		try {
			JsonNode root = objectMapper.readTree(json);
			if (!root.isObject() || root.size() != 1) {
				return Optional.empty();
			}
			JsonNode value = root.get("answerable");
			if (value == null || !value.isBoolean()) {
				return Optional.empty();
			}
			return Optional.of(value.booleanValue());
		} catch (Exception ex) {
			return Optional.empty();
		}
	}

	private static RestClient createRestClient(LlmProperties properties) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(properties.getTimeoutMs());
		requestFactory.setReadTimeout(properties.getTimeoutMs());
		return RestClient.builder()
				.baseUrl(properties.getBaseUrl())
				.requestFactory(requestFactory)
				.build();
	}

	private static String responseContent(ChatCompletionResponse response) {
		if (response == null || response.choices() == null || response.choices().isEmpty()) {
			return null;
		}
		ChatMessage message = response.choices().get(0).message();
		return message == null ? null : message.content();
	}

	private static String buildUserPrompt(String question, List<ArticleEvidence> articles) {
		StringBuilder prompt = new StringBuilder("사용자 질문:\n")
				.append(question)
				.append("\n\n검색된 법령 조문:\n");

		articles.stream().limit(MAX_ARTICLES).forEach(article -> prompt
				.append(formatHeading(article))
				.append('\n')
				.append(truncate(article.content(), CONTENT_MAX_LENGTH))
				.append("\n\n"));
		return prompt.toString().stripTrailing();
	}

	private static String formatHeading(ArticleEvidence article) {
		String articleNo = article.articleNo();
		String formattedNo = articleNo != null && articleNo.startsWith("제")
				? articleNo
				: "제" + articleNo + "조";
		return article.lawName() + " " + formattedNo + "(" + article.articleTitle() + ")";
	}

	private static String truncate(String content, int maxLength) {
		if (content == null || content.length() <= maxLength) {
			return content == null ? "" : content;
		}
		return content.substring(0, maxLength) + "...";
	}

	private static String extractFirstJsonObject(String content) {
		int start = content.indexOf('{');
		if (start < 0) {
			return null;
		}

		int depth = 0;
		boolean inString = false;
		boolean escaped = false;
		for (int i = start; i < content.length(); i++) {
			char current = content.charAt(i);
			if (inString) {
				if (escaped) {
					escaped = false;
				} else if (current == '\\') {
					escaped = true;
				} else if (current == '"') {
					inString = false;
				}
				continue;
			}

			if (current == '"') {
				inString = true;
			} else if (current == '{') {
				depth++;
			} else if (current == '}' && --depth == 0) {
				return content.substring(start, i + 1);
			}
		}
		return null;
	}

	public record ArticleEvidence(
			String lawName,
			String articleNo,
			String articleTitle,
			String content
	) {
	}

	private record ChatCompletionRequest(String model, int temperature, List<ChatMessage> messages) {
	}

	private record ChatCompletionResponse(List<Choice> choices) {
	}

	private record Choice(ChatMessage message) {
	}

	private record ChatMessage(String role, String content) {
	}
}
