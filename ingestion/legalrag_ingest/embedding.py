"""Embedding backends.

MockEmbeddingClient implements a deterministic, purely synthetic embedding
used for plumbing tests end-to-end (ingestion → pgvector → search API)
without needing a real embedding model. It carries NO semantic meaning —
identical text always maps to the identical unit vector (cosine similarity
1.0 with itself), which is exactly the property the E2E smoke test and the
cross-language golden-value tests rely on.

The algorithm is intentionally simple and MUST be implemented identically
in Java (see api/.../MockEmbeddingClient.java) so that a text embedded by
either side is bit-for-bit the same vector:

  1. Normalize text: Unicode NFC, lowercase, strip leading/trailing whitespace.
  2. d = SHA-256(utf-8 bytes of normalized text)          (32-byte digest)
  3. For i in 0..1023:
       u = big-endian uint32 of SHA-256(d || be32(i))[0:4]
       f_i = (u / 2**32) * 2 - 1                          (maps to [-1, 1))
  4. L2-normalize the resulting 1024-dim vector.

OpenAiEmbeddingClient calls a real OpenAI-compatible /v1/embeddings
endpoint (e.g. an OpenAI-compatible server serving bge-m3).
"""
from __future__ import annotations

import hashlib
import math
import unicodedata
from typing import Protocol

import requests

EMBEDDING_DIM = 1024


class EmbeddingClient(Protocol):
    def embed(self, texts: list[str]) -> list[list[float]]: ...


def embedding_input(law_name: str, content: str) -> str:
    # Article embeddings include the law name as a routing signal; query
    # embeddings intentionally remain the raw user query.
    return f"{law_name}\n{content}"


def _normalize_text(text: str) -> str:
    return unicodedata.normalize("NFC", text).lower().strip()


def mock_embed_one(text: str) -> list[float]:
    """Deterministic "plumbing-test" embedding for a single string.
    See module docstring for the exact algorithm (must match the Java impl)."""
    normalized = _normalize_text(text)
    digest = hashlib.sha256(normalized.encode("utf-8")).digest()

    vector = [0.0] * EMBEDDING_DIM
    for i in range(EMBEDDING_DIM):
        block = hashlib.sha256(digest + i.to_bytes(4, "big")).digest()
        u = int.from_bytes(block[0:4], "big")
        vector[i] = (u / 2**32) * 2 - 1

    norm = math.sqrt(sum(x * x for x in vector))
    if norm == 0:
        return vector
    return [x / norm for x in vector]


class MockEmbeddingClient:
    """No semantic meaning — see module docstring."""

    def embed(self, texts: list[str]) -> list[list[float]]:
        return [mock_embed_one(t) for t in texts]


class OpenAiEmbeddingClient:
    """Calls an OpenAI-compatible /v1/embeddings endpoint (e.g. a local
    bge-m3 server). Never defaults to a real hosted endpoint or an API key —
    base_url must be supplied explicitly by the caller."""

    def __init__(self, base_url: str, model: str = "bge-m3", timeout: float = 60.0):
        self.base_url = base_url.rstrip("/")
        self.model = model
        self.timeout = timeout

    def embed(self, texts: list[str]) -> list[list[float]]:
        resp = requests.post(
            f"{self.base_url}/v1/embeddings",
            json={"model": self.model, "input": texts},
            timeout=self.timeout,
        )
        resp.raise_for_status()
        body = resp.json()
        # Standard OpenAI embeddings response shape: data[] sorted by index.
        data = sorted(body["data"], key=lambda d: d["index"])
        return [d["embedding"] for d in data]


def get_client(mode: str, base_url: str | None = None) -> EmbeddingClient:
    if mode == "mock":
        return MockEmbeddingClient()
    if mode == "openai":
        if not base_url:
            raise ValueError("openai 임베딩 모드는 --base-url이 필요합니다")
        return OpenAiEmbeddingClient(base_url=base_url)
    raise ValueError(f"알 수 없는 embedding mode: {mode}")
