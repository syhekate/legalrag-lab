package com.legalrag.api.search;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "legalrag.llm")
public class LlmProperties {

	private boolean enabled = false;
	private String baseUrl = "http://localhost:8082";
	private String model = "local";
	private int timeoutMs = 8000;
	private int maxAnswerChars = 500;

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public String getBaseUrl() {
		return baseUrl;
	}

	public void setBaseUrl(String baseUrl) {
		this.baseUrl = baseUrl;
	}

	public String getModel() {
		return model;
	}

	public void setModel(String model) {
		this.model = model;
	}

	public int getTimeoutMs() {
		return timeoutMs;
	}

	public void setTimeoutMs(int timeoutMs) {
		this.timeoutMs = timeoutMs;
	}

	public int getMaxAnswerChars() {
		return maxAnswerChars;
	}

	public void setMaxAnswerChars(int maxAnswerChars) {
		this.maxAnswerChars = maxAnswerChars;
	}
}
