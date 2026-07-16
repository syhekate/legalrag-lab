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
			당신은 법률 검색 결과의 답변 가능성을 판정하고 근거 기반 답변을 생성하는 엄격한 시스템입니다.
			사용자 질문과 검색된 상위 법령 조문만 검토하여 다음 규칙을 모두 따르세요.
			1. 최소 한 개의 제공 조문에 질문에 직접 답할 근거가 있을 때만 answerable을 true로 판정하세요. 주제만 관련되고 직접 근거가 없으면 false입니다.
			2. answerable이 true이면 answer를 한국어 2~3문장으로 작성하고, 근거 조문을 '법령명 제N조' 형식으로 문장 안에 인용하세요.
			3. answer에는 제공된 조문의 정보만 사용하세요. 외부 지식, 법률 조언, 구체적 사안에 대한 판단이나 예측을 포함하지 마세요.
			4. answerable이 false이면 answer는 반드시 null이어야 합니다.
			5. 마크다운, 코드 펜스, 설명을 덧붙이지 말고 오직 다음 형식의 JSON 객체만 응답하세요: {"answerable": true|false, "answer": "..."|null}
			""".strip();

	private static final Logger log = LoggerFactory.getLogger(AnswerabilityClient.class);
	private static final int MAX_ARTICLES = 5;
	private static final int CONTENT_MAX_LENGTH = 800;

	private final RestClient restClient;
	private final ObjectMapper objectMapper;
	private final String model;
	private final int maxAnswerChars;

	@Autowired
	public AnswerabilityClient(LlmProperties properties, ObjectMapper objectMapper) {
		this(createRestClient(properties), objectMapper, properties.getModel(), properties.getMaxAnswerChars());
	}

	AnswerabilityClient(RestClient restClient, ObjectMapper objectMapper, String model, int maxAnswerChars) {
		this.restClient = restClient;
		this.objectMapper = objectMapper;
		this.model = model;
		this.maxAnswerChars = maxAnswerChars;
	}

	public Optional<Judgment> judge(String question, List<ArticleEvidence> articles) {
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
			Optional<Judgment> judgment = parseJudgment(content);
			if (judgment.isEmpty()) {
				log.warn("LLM answerability and answer response could not be parsed");
			}
			return judgment;
		} catch (RuntimeException ex) {
			log.warn("LLM answerability and answer request failed; continuing without a judgment", ex);
			return Optional.empty();
		}
	}

	Optional<Judgment> parseJudgment(String content) {
		if (content == null) {
			return Optional.empty();
		}

		String json = extractFirstJsonObject(content);
		if (json == null) {
			return Optional.empty();
		}

		try {
			JsonNode root = objectMapper.readTree(json);
			if (!root.isObject() || root.size() < 1 || root.size() > 2 || !hasOnlyExpectedFields(root)) {
				return Optional.empty();
			}
			JsonNode answerableValue = root.get("answerable");
			if (answerableValue == null || !answerableValue.isBoolean()) {
				return Optional.empty();
			}

			boolean answerable = answerableValue.booleanValue();
			JsonNode answerValue = root.get("answer");
			String answer = answerable && answerValue != null && answerValue.isTextual()
					? normalizeAnswer(answerValue.textValue())
					: null;
			return Optional.of(new Judgment(answerable, answer));
		} catch (Exception ex) {
			return Optional.empty();
		}
	}

	private static boolean hasOnlyExpectedFields(JsonNode root) {
		var fieldNames = root.fieldNames();
		while (fieldNames.hasNext()) {
			String fieldName = fieldNames.next();
			if (!fieldName.equals("answerable") && !fieldName.equals("answer")) {
				return false;
			}
		}
		return true;
	}

	private String normalizeAnswer(String answer) {
		if (answer == null || answer.isBlank()) {
			return null;
		}

		String normalized = answer.strip();
		if (normalized.length() <= maxAnswerChars) {
			return normalized;
		}

		String withinLimit = normalized.substring(0, maxAnswerChars);
		for (int i = withinLimit.length() - 1; i >= 0; i--) {
			char current = withinLimit.charAt(i);
			if (current == '.' || current == '?' || current == '!' || current == '。') {
				return withinLimit.substring(0, i + 1).stripTrailing();
			}
		}
		return withinLimit.stripTrailing();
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

	public record Judgment(boolean answerable, String answer) {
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
