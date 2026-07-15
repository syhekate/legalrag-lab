"""Mock-embedding determinism, unit-norm, and cross-language golden value."""
import math
import unittest

from legalrag_ingest.embedding import (
    EMBEDDING_DIM,
    MockEmbeddingClient,
    embedding_input,
    mock_embed_one,
)


class MockEmbeddingTest(unittest.TestCase):
    def test_dimension(self):
        v = mock_embed_one("근로기준법")
        self.assertEqual(len(v), EMBEDDING_DIM)

    def test_unit_norm(self):
        v = mock_embed_one("제2조(정의)")
        norm = math.sqrt(sum(x * x for x in v))
        self.assertAlmostEqual(norm, 1.0, places=9)

    def test_deterministic(self):
        v1 = mock_embed_one("동일한 텍스트")
        v2 = mock_embed_one("동일한 텍스트")
        self.assertEqual(v1, v2)

    def test_embedding_input_is_deterministic_with_law_name_prefix(self):
        first = embedding_input("스토킹범죄의 처벌 등에 관한 법률", "제1조(목적) 본문")
        second = embedding_input("스토킹범죄의 처벌 등에 관한 법률", "제1조(목적) 본문")

        self.assertEqual(first, "스토킹범죄의 처벌 등에 관한 법률\n제1조(목적) 본문")
        self.assertEqual(mock_embed_one(first), mock_embed_one(second))

    def test_normalization_insensitive_to_case_and_whitespace(self):
        v1 = mock_embed_one("Worker")
        v2 = mock_embed_one("  worker  ")
        self.assertEqual(v1, v2)

    def test_different_text_different_vector(self):
        v1 = mock_embed_one("근로자")
        v2 = mock_embed_one("사용자")
        self.assertNotEqual(v1, v2)

    def test_identical_text_cosine_one(self):
        v1 = mock_embed_one("근로계약")
        v2 = mock_embed_one("근로계약")
        cosine = sum(a * b for a, b in zip(v1, v2))
        self.assertAlmostEqual(cosine, 1.0, places=9)

    def test_client_batches(self):
        client = MockEmbeddingClient()
        vectors = client.embed(["가", "나", "다"])
        self.assertEqual(len(vectors), 3)
        self.assertEqual(vectors[0], mock_embed_one("가"))

    def test_golden_value_geunloja(self):
        """Cross-language contract pin: the exact string "근로자" must embed
        to this vector. The Java MockEmbeddingClient test hard-codes the
        same three values — if either side's algorithm drifts, one of the
        two tests will fail."""
        v = mock_embed_one("근로자")
        self.assertAlmostEqual(v[0], 0.02538927418374395, places=12)
        self.assertAlmostEqual(v[1], -0.006887523249490849, places=12)
        self.assertAlmostEqual(v[2], 0.04218073161730256, places=12)


if __name__ == "__main__":
    unittest.main()
