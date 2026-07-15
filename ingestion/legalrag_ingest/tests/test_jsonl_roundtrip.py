"""JSONL round-trip: parse fixture -> write JSONL -> read back -> compare."""
import json
import os
import tempfile
import unittest
from dataclasses import asdict

from legalrag_ingest.cli import _read_jsonl, _write_jsonl
from legalrag_ingest.parse import parse_articles, parse_law_header

FIXTURES = os.path.join(os.path.dirname(__file__), "fixtures")


class JsonlRoundtripTest(unittest.TestCase):
    def test_roundtrip_preserves_law_and_articles(self):
        with open(os.path.join(FIXTURES, "labor_law_sample.json"), encoding="utf-8") as f:
            law_json = json.load(f)

        expected_header = parse_law_header(law_json)
        expected_articles = parse_articles(law_json)

        with tempfile.TemporaryDirectory() as tmp:
            out_path = os.path.join(tmp, "out.jsonl")
            _write_jsonl(law_json, out_path)

            self.assertTrue(os.path.exists(out_path))
            with open(out_path, encoding="utf-8") as f:
                lines = [line for line in f if line.strip()]
            # 1 law header + N articles
            self.assertEqual(len(lines), 1 + len(expected_articles))

            law_header, articles = _read_jsonl(out_path)

        self.assertEqual(law_header["law_name"], expected_header.law_name)
        self.assertEqual(law_header["mst"], expected_header.mst)
        self.assertEqual(law_header["effective_date"], expected_header.effective_date)

        self.assertEqual(len(articles), len(expected_articles))
        for actual, expected in zip(articles, expected_articles):
            self.assertEqual(actual["article_no"], expected.article_no)
            self.assertEqual(actual["article_title"], expected.article_title)
            self.assertEqual(actual["content"], expected.content)
            self.assertEqual(actual["source_url"], expected.source_url)

    def test_each_line_is_valid_json_with_type(self):
        with open(os.path.join(FIXTURES, "labor_law_sample.json"), encoding="utf-8") as f:
            law_json = json.load(f)

        with tempfile.TemporaryDirectory() as tmp:
            out_path = os.path.join(tmp, "out.jsonl")
            _write_jsonl(law_json, out_path)
            with open(out_path, encoding="utf-8") as f:
                for line in f:
                    record = json.loads(line)
                    self.assertIn(record["type"], ("law", "article"))


if __name__ == "__main__":
    unittest.main()
