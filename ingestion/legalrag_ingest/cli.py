"""argparse-based CLI dispatcher for `python -m legalrag_ingest`."""
from __future__ import annotations

import argparse
import json
import sys
from dataclasses import asdict

import psycopg

from legalrag_ingest.embedding import embedding_input, get_client
from legalrag_ingest.fetch import fetch_law, get_oc
from legalrag_ingest.parse import parse_articles, parse_law_header
from legalrag_ingest.db import upsert_article, upsert_law


def _write_jsonl(law_json: dict, out_path: str) -> None:
    header = parse_law_header(law_json)
    articles = parse_articles(law_json)

    with open(out_path, "w", encoding="utf-8") as f:
        f.write(json.dumps({"type": "law", **asdict(header)}, ensure_ascii=False) + "\n")
        for article in articles:
            f.write(json.dumps({"type": "article", **asdict(article)}, ensure_ascii=False) + "\n")


def cmd_fetch(args: argparse.Namespace) -> int:
    get_oc()  # fail fast with a clear message if LAWGO_OC is unset
    law_json = fetch_law(args.law)
    _write_jsonl(law_json, args.out)
    print(f"저장 완료: {args.out}")
    return 0


def _read_jsonl(path: str) -> tuple[dict, list[dict]]:
    law_header: dict | None = None
    articles: list[dict] = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            record = json.loads(line)
            if record.get("type") == "law":
                law_header = record
            elif record.get("type") == "article":
                articles.append(record)
    if law_header is None:
        raise ValueError(f"{path}에 law 헤더 라인이 없습니다")
    return law_header, articles


def cmd_load(args: argparse.Namespace) -> int:
    law_header, articles = _read_jsonl(args.jsonl)
    client = get_client(args.embedding_mode, base_url=args.base_url)

    texts = [embedding_input(law_header["law_name"], a["content"]) for a in articles]
    embeddings = client.embed(texts) if texts else []

    with psycopg.connect(args.db) as conn:
        with conn.transaction():
            law_id = upsert_law(
                conn,
                {
                    "law_name": law_header["law_name"],
                    "mst": law_header["mst"],
                    "promulgation_no": law_header.get("promulgation_no"),
                    "effective_date": law_header.get("effective_date"),
                    "source_url": law_header.get("source_url"),
                },
            )
            for article, embedding in zip(articles, embeddings):
                upsert_article(conn, law_id, article, embedding)

    print(f"적재 완료: law={law_header['law_name']} articles={len(articles)}")
    return 0


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="legalrag_ingest")
    sub = parser.add_subparsers(dest="command", required=True)

    p_fetch = sub.add_parser("fetch", help="법령명으로 조문 전문을 내려받아 JSONL로 저장")
    p_fetch.add_argument("--law", required=True, help="법령명 한글 (예: 근로기준법)")
    p_fetch.add_argument("--out", required=True, help="출력 JSONL 경로")
    p_fetch.set_defaults(func=cmd_fetch)

    p_load = sub.add_parser("load", help="JSONL을 임베딩 계산 후 DB에 적재")
    p_load.add_argument("--jsonl", required=True, help="fetch로 생성한 JSONL 경로")
    p_load.add_argument("--db", required=True, help="Postgres DSN (예: postgresql://legalrag:legalrag@localhost:5432/legalrag)")
    p_load.add_argument("--embedding-mode", choices=["mock", "openai"], default="mock")
    p_load.add_argument("--base-url", default=None, help="openai 모드일 때 임베딩 서버 base URL")
    p_load.set_defaults(func=cmd_load)

    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main())
