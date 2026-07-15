package com.legalrag.api.embedding;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.Locale;

/**
 * Deterministic, purely synthetic embedding used for plumbing tests
 * end-to-end (ingestion → pgvector → search API) without a real embedding
 * model. It carries NO semantic meaning — identical text always maps to
 * the identical unit vector (cosine similarity 1.0 with itself).
 *
 * <p>This algorithm MUST match the Python implementation exactly
 * (ingestion/legalrag_ingest/embedding.py:mock_embed_one) so that a text
 * embedded by either side is bit-for-bit the same vector:
 *
 * <ol>
 *   <li>Normalize text: Unicode NFC, lowercase, strip leading/trailing whitespace.</li>
 *   <li>d = SHA-256(utf-8 bytes of normalized text) (32-byte digest)</li>
 *   <li>For i in 0..1023: u = big-endian uint32 of SHA-256(d || be32(i))[0:4];
 *       f_i = (u / 2^32) * 2 - 1 (maps to [-1, 1))</li>
 *   <li>L2-normalize the resulting 1024-dim vector.</li>
 * </ol>
 */
public class MockEmbeddingClient implements EmbeddingClient {

	@Override
	public float[] embed(String text) {
		return mockEmbed(text);
	}

	public static float[] mockEmbed(String text) {
		String normalized = Normalizer.normalize(text, Normalizer.Form.NFC)
				.toLowerCase(Locale.ROOT)
				.strip();

		MessageDigest sha256 = sha256();
		byte[] digest = sha256.digest(normalized.getBytes(StandardCharsets.UTF_8));

		double[] raw = new double[DIMENSION];
		for (int i = 0; i < DIMENSION; i++) {
			sha256.reset();
			sha256.update(digest);
			sha256.update(ByteBuffer.allocate(4).putInt(i).array());
			byte[] block = sha256.digest();

			long u = ((long) (block[0] & 0xFF) << 24)
					| ((long) (block[1] & 0xFF) << 16)
					| ((long) (block[2] & 0xFF) << 8)
					| ((long) (block[3] & 0xFF));

			raw[i] = (u / 4294967296.0) * 2 - 1; // u / 2^32 * 2 - 1
		}

		double norm = 0.0;
		for (double v : raw) {
			norm += v * v;
		}
		norm = Math.sqrt(norm);

		float[] result = new float[DIMENSION];
		for (int i = 0; i < DIMENSION; i++) {
			result[i] = norm == 0 ? 0f : (float) (raw[i] / norm);
		}
		return result;
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 알고리즘을 사용할 수 없습니다", e);
		}
	}
}
