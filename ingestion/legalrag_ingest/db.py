"""Postgres/pgvector persistence for the `load` subcommand.

Uses psycopg3 directly (no ORM) and upserts on the natural keys defined in
db/init/01_schema.sql: law.mst and article.(law_id, article_no).
"""
from __future__ import annotations

import psycopg


def _vector_literal(values: list[float]) -> str:
    """Encode a Python float list as a pgvector literal: '[0.1,0.2,...]'"""
    return "[" + ",".join(repr(v) for v in values) + "]"


def upsert_law(conn: psycopg.Connection, law: dict) -> int:
    row = conn.execute(
        """
        INSERT INTO law (law_name, mst, promulgation_no, effective_date, source_url)
        VALUES (%(law_name)s, %(mst)s, %(promulgation_no)s, %(effective_date)s, %(source_url)s)
        ON CONFLICT (mst) DO UPDATE SET
            law_name = EXCLUDED.law_name,
            promulgation_no = EXCLUDED.promulgation_no,
            effective_date = EXCLUDED.effective_date,
            source_url = EXCLUDED.source_url
        RETURNING id
        """,
        law,
    ).fetchone()
    return row[0]


def upsert_article(conn: psycopg.Connection, law_id: int, article: dict, embedding: list[float]) -> None:
    conn.execute(
        """
        INSERT INTO article (law_id, article_no, article_title, content, source_url, embedding)
        VALUES (%(law_id)s, %(article_no)s, %(article_title)s, %(content)s, %(source_url)s, %(embedding)s::vector)
        ON CONFLICT (law_id, article_no) DO UPDATE SET
            article_title = EXCLUDED.article_title,
            content = EXCLUDED.content,
            source_url = EXCLUDED.source_url,
            embedding = EXCLUDED.embedding
        """,
        {
            "law_id": law_id,
            "article_no": article["article_no"],
            "article_title": article.get("article_title"),
            "content": article["content"],
            "source_url": article.get("source_url"),
            "embedding": _vector_literal(embedding),
        },
    )
