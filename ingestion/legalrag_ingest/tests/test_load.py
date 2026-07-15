"""Load-time embedding input construction and persistence boundaries."""
import argparse
import json
import os
import tempfile
import unittest
from unittest.mock import MagicMock, patch

from legalrag_ingest.cli import cmd_load
from legalrag_ingest.embedding import embedding_input


class RecordingEmbeddingClient:
    def __init__(self):
        self.texts = None

    def embed(self, texts):
        self.texts = texts
        return [[0.25] for _ in texts]


class LoadEmbeddingInputTest(unittest.TestCase):
    def test_both_modes_embed_prefixed_text_but_store_bare_content(self):
        law_name = "스토킹범죄의 처벌 등에 관한 법률"
        content = "제1조(목적) 이 법은 스토킹범죄를 예방한다."

        with tempfile.TemporaryDirectory() as tmp:
            jsonl_path = os.path.join(tmp, "law.jsonl")
            with open(jsonl_path, "w", encoding="utf-8") as f:
                f.write(json.dumps({"type": "law", "law_name": law_name, "mst": "1"}) + "\n")
                f.write(
                    json.dumps(
                        {
                            "type": "article",
                            "article_no": "1",
                            "article_title": "목적",
                            "content": content,
                            "source_url": "https://www.law.go.kr/법령/테스트법/제1조",
                        },
                        ensure_ascii=False,
                    )
                    + "\n"
                )

            for mode in ("mock", "openai"):
                with self.subTest(mode=mode):
                    client = RecordingEmbeddingClient()
                    connection = MagicMock()
                    args = argparse.Namespace(
                        jsonl=jsonl_path,
                        db="postgresql://localhost/legalrag",
                        embedding_mode=mode,
                        base_url="http://localhost:8081" if mode == "openai" else None,
                    )

                    with (
                        patch("legalrag_ingest.cli.get_client", return_value=client) as get_client,
                        patch("legalrag_ingest.cli.psycopg.connect") as connect,
                        patch("legalrag_ingest.cli.upsert_law", return_value=7),
                        patch("legalrag_ingest.cli.upsert_article") as upsert_article,
                    ):
                        connect.return_value.__enter__.return_value = connection
                        self.assertEqual(cmd_load(args), 0)

                    get_client.assert_called_once_with(mode, base_url=args.base_url)
                    self.assertEqual(client.texts, [embedding_input(law_name, content)])
                    stored_article = upsert_article.call_args.args[2]
                    self.assertEqual(stored_article["content"], content)
                    self.assertNotEqual(stored_article["content"], client.texts[0])


if __name__ == "__main__":
    unittest.main()
