"""Pure parsing helpers for 국가법령정보센터 DRF API JSON.

No network I/O lives in this module on purpose: everything here is a plain
function over already-fetched JSON (dict/list), which keeps it trivially
testable against static fixtures (see tests/fixtures/).
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Any


@dataclass(frozen=True)
class LawHeader:
    law_name: str
    mst: str
    promulgation_no: str | None
    effective_date: str | None  # ISO YYYY-MM-DD, or None
    source_url: str


@dataclass(frozen=True)
class Article:
    article_no: str
    article_title: str | None
    content: str
    source_url: str


def _as_list(value: Any) -> list[Any]:
    """The DRF API represents "0 or 1" repeated elements as a bare object
    and "2+" as a JSON array. Normalize both shapes to a list."""
    if value is None:
        return []
    if isinstance(value, list):
        return value
    return [value]


def _yyyymmdd_to_iso(value: str | None) -> str | None:
    if not value or len(value) != 8 or not value.isdigit():
        return None
    return f"{value[0:4]}-{value[4:6]}-{value[6:8]}"


def resolve_mst(search_json: dict, prefer_current: bool = True) -> str:
    """Pick the MST (법령일련번호) for a law-name search result.

    Expects the lawSearch.do JSON shape:
        {"LawSearch": {"law": [{"법령일련번호": "...", "현행연혁코드": "현행", ...}, ...]}}
    ("law" may be a single object instead of a list when there's exactly
    one hit — normalized via _as_list.)

    When prefer_current is True (default), picks the first entry whose
    현행연혁코드 == "현행" (in force / current). Falls back to the first
    entry if none is marked 현행.
    """
    results = search_json.get("LawSearch", search_json)
    entries = _as_list(results.get("law"))
    if not entries:
        raise ValueError("법령 검색 결과가 없습니다 (law 항목 없음)")

    if prefer_current:
        for entry in entries:
            if entry.get("현행연혁코드") == "현행":
                return str(entry["법령일련번호"])

    return str(entries[0]["법령일련번호"])


def _as_text(value) -> str:
    """Normalize a content field to text.

    Real lawService.do responses sometimes deliver 조문내용/항내용/호내용/목내용
    as a list of strings (multi-run text) instead of a single string.
    """
    if value is None:
        return ""
    if isinstance(value, list):
        return "\n".join(_as_text(v) for v in value if v is not None)
    return str(value)


def _flatten_ho(ho) -> str:
    if not isinstance(ho, dict):
        return _as_text(ho)
    lines = [_as_text(ho.get("호내용"))]
    for mok in _as_list(ho.get("목")):
        lines.append(_as_text(mok.get("목내용")) if isinstance(mok, dict) else _as_text(mok))
    return "\n".join(line for line in lines if line)


def _flatten_hang(hang) -> str:
    if not isinstance(hang, dict):
        return _as_text(hang)
    lines = [_as_text(hang.get("항내용"))]
    for ho in _as_list(hang.get("호")):
        lines.append(_flatten_ho(ho))
    return "\n".join(line for line in lines if line)


def _article_no(unit: dict) -> str:
    """조문번호 + optional 조문가지번호 → "7" or "7-2" style."""
    no = str(unit["조문번호"])
    gaji = unit.get("조문가지번호")
    if gaji and str(gaji) not in ("", "0", "00"):
        return f"{no}-{gaji}"
    return no


def _source_url(law_name: str, unit: dict) -> str:
    no = str(unit["조문번호"])
    gaji = unit.get("조문가지번호")
    if gaji and str(gaji) not in ("", "0", "00"):
        label = f"{no}조의{gaji}"
    else:
        label = f"{no}조"
    return f"https://www.law.go.kr/법령/{law_name}/제{label}"


def parse_law_header(law_json: dict, source_url_base: str | None = None) -> LawHeader:
    """Build the law header from a lawService.do response's 기본정보 block."""
    root = law_json["법령"]
    info = root["기본정보"]
    law_name = info["법령명_한글"]
    return LawHeader(
        law_name=law_name,
        mst=str(root.get("법령키", "")),
        promulgation_no=info.get("공포번호"),
        effective_date=_yyyymmdd_to_iso(info.get("시행일자")),
        source_url=source_url_base or f"https://www.law.go.kr/법령/{law_name}",
    )


def parse_articles(law_json: dict) -> list[Article]:
    """Flatten 법령.조문.조문단위 into Article records.

    Only entries with 조문여부 == "조문" are kept (조문여부 == "전문" marks
    structural headers like chapter titles, which carry no article text).

    Article content = 조문내용, followed by each 항's 항내용 and its nested
    호 (항내용/호내용, and 호 may itself carry 목/목내용) flattened with
    newlines, in document order.
    """
    root = law_json["법령"]
    law_name = root["기본정보"]["법령명_한글"]
    units = _as_list(root["조문"]["조문단위"])

    articles: list[Article] = []
    for unit in units:
        if unit.get("조문여부") != "조문":
            continue

        lines = [_as_text(unit.get("조문내용"))]
        for hang in _as_list(unit.get("항")):
            lines.append(_flatten_hang(hang))
        content = "\n".join(line for line in lines if line)

        articles.append(
            Article(
                article_no=_article_no(unit),
                article_title=unit.get("조문제목"),
                content=content,
                source_url=_source_url(law_name, unit),
            )
        )
    return articles
