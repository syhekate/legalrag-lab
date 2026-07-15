"""Network calls against the 국가법령정보센터 DRF OpenAPI.

Requires the LAWGO_OC environment variable — your OC (기관코드/이메일 ID)
issued at https://open.law.go.kr after registering an account and an
OpenAPI application. There is no default value: if LAWGO_OC is unset, this
module raises a clear error rather than silently calling the API as a
"test" account (that account is shared/rate-limited and must not be baked
into committed code).
"""
from __future__ import annotations

import os

import requests

from legalrag_ingest.parse import resolve_mst

LAW_SEARCH_URL = "http://www.law.go.kr/DRF/lawSearch.do"
LAW_SERVICE_URL = "http://www.law.go.kr/DRF/lawService.do"


def get_oc() -> str:
    oc = os.environ.get("LAWGO_OC")
    if not oc:
        raise RuntimeError(
            "LAWGO_OC 환경변수가 설정되지 않았습니다. "
            "https://open.law.go.kr 에서 계정을 만들고 OpenAPI 활용신청 후 "
            "발급받은 OC 값을 `export LAWGO_OC=...`로 설정하세요."
        )
    return oc


def search_law(law_name: str, oc: str | None = None, timeout: float = 15.0) -> dict:
    """Resolve a Korean law name to its lawService.do MST (법령일련번호)."""
    oc = oc or get_oc()
    resp = requests.get(
        LAW_SEARCH_URL,
        params={"OC": oc, "target": "law", "type": "JSON", "query": law_name},
        timeout=timeout,
    )
    resp.raise_for_status()
    return resp.json()


def fetch_law_json(mst: str, oc: str | None = None, timeout: float = 15.0) -> dict:
    """Download the full law body (조문 등) for a given MST."""
    oc = oc or get_oc()
    resp = requests.get(
        LAW_SERVICE_URL,
        params={"OC": oc, "target": "law", "MST": mst, "type": "JSON"},
        timeout=timeout,
    )
    resp.raise_for_status()
    return resp.json()


def fetch_law(law_name: str, oc: str | None = None) -> dict:
    """Full resolve-then-fetch flow for `fetch --law <name>`."""
    oc = oc or get_oc()
    search_json = search_law(law_name, oc=oc)
    mst = resolve_mst(search_json)
    return fetch_law_json(mst, oc=oc)
