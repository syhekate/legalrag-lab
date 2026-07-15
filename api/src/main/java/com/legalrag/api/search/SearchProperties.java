package com.legalrag.api.search;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "legalrag.search")
public class SearchProperties {

	public enum Mode {
		DENSE,
		HYBRID
	}

	private Mode mode = Mode.DENSE;
	private double denseWeight = 0.7;

	public Mode getMode() {
		return mode;
	}

	public void setMode(Mode mode) {
		this.mode = mode;
	}

	public double getDenseWeight() {
		return denseWeight;
	}

	public void setDenseWeight(double denseWeight) {
		this.denseWeight = denseWeight;
	}

	public boolean isHybrid() {
		return mode == Mode.HYBRID;
	}

	double fuseScores(double cosineSimilarity, double trgmSimilarity) {
		return denseWeight * cosineSimilarity + (1.0 - denseWeight) * trgmSimilarity;
	}
}
