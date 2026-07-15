"""legalrag_ingest: CLI for fetching Korean statute text from the national
law information center (국가법령정보센터) DRF OpenAPI and loading it into the
LegalRAG Lab pgvector database.

Two subcommands, run via `python -m legalrag_ingest <command>`:

- ``fetch``: resolve a law name to its MST (법령일련번호), download the full
  article text, and write it out as JSONL (one law header line + one line
  per article).
- ``load``: read a JSONL file produced by ``fetch``, compute embeddings
  (mock or via an OpenAI-compatible embeddings endpoint), and upsert the
  law + articles into Postgres/pgvector. Article embedding input is
  ``<law name>\n<bare article content>`` to provide a law-routing signal,
  while stored article content and Java-side user-query input stay bare.
"""

__all__ = ["__version__"]

__version__ = "0.1.0"
