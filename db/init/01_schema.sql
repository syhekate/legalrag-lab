-- LegalRAG Lab schema (P1 vertical slice)
-- pgvector extension + law/article tables.
-- No ANN index is created: the dataset targeted by P1 is small enough
-- for an exact (brute-force) nearest-neighbor scan via `<=>` (cosine distance).

CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Existing DB volumes must apply the pg_trgm extension and GIN index manually;
-- Docker init scripts run only when a fresh volume is initialized.

-- mst (법령일련번호) is the natural key used by the ingestion `load` upsert
-- (ON CONFLICT (mst) ...), so it must be unique even though the spec only
-- calls out the article uniqueness constraint explicitly.
CREATE TABLE IF NOT EXISTS law (
    id              SERIAL PRIMARY KEY,
    law_name        TEXT NOT NULL,
    mst             TEXT NOT NULL UNIQUE,
    promulgation_no TEXT,
    effective_date  DATE,
    source_url      TEXT
);

CREATE TABLE IF NOT EXISTS article (
    id              SERIAL PRIMARY KEY,
    law_id          INTEGER NOT NULL REFERENCES law(id) ON DELETE CASCADE,
    article_no      TEXT NOT NULL,
    article_title   TEXT,
    content         TEXT NOT NULL,
    source_url      TEXT,
    embedding       VECTOR(1024),
    CONSTRAINT uq_article_law_no UNIQUE (law_id, article_no)
);

CREATE INDEX IF NOT EXISTS idx_article_content_trgm
    ON article USING gin (content gin_trgm_ops);
