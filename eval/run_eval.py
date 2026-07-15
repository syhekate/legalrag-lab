#!/usr/bin/env python3
"""LegalRAG Lab black-box retrieval evaluator."""
from __future__ import annotations
import argparse, json, math, re, statistics, sys, time
from collections import defaultdict
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
import requests
try:
    import yaml
except ImportError:  # JSON is a YAML subset; useful for dependency-bootstrap diagnostics.
    yaml = None

def normalize_law(v: Any) -> str: return re.sub(r"\s+", "", str(v or ""))
def normalize_article(v: Any) -> str:
    s = re.sub(r"\s+", "", str(v or ""))
    s = re.sub(r"^제", "", s); s = re.sub(r"조$", "", s)
    return re.sub(r"(?:의|-)", "-", s)

def matches_expected(result, evidence):
    law, article = normalize_law(result.get("lawName")), normalize_article(result.get("articleNo"))
    return any(law == normalize_law(e.get("law")) and article in {normalize_article(a) for a in e.get("articles", [])} for e in evidence)

def score_positive(results, evidence):
    rank = next((i for i, r in enumerate(results[:5], 1) if matches_expected(r, evidence)), None)
    return {"hit_at_5": int(rank is not None), "first_relevant_rank": rank, "reciprocal_rank": 1 / rank if rank else 0.0}

def aggregate_positive(rows):
    n = len(rows)
    return {"count": n, "recall_at_5": sum(r["metrics"]["hit_at_5"] for r in rows) / n if n else 0.0,
            "mrr": sum(r["metrics"]["reciprocal_rank"] for r in rows) / n if n else 0.0}

def percentile(values, q):
    if not values: return None
    a = sorted(values); x = (len(a)-1)*q; lo, hi = math.floor(x), math.ceil(x)
    return a[lo] if lo == hi else a[lo]*(hi-x)+a[hi]*(x-lo)

def call_search(base_url, query, timeout):
    url = f"{base_url.rstrip('/')}/api/search"; started = time.perf_counter()
    try:
        response = requests.post(url, json={"query": query, "topK": 5}, timeout=timeout)
        response.raise_for_status(); payload = response.json()
    except (requests.RequestException, ValueError) as exc:
        raise RuntimeError(f"API 호출 실패 ({url}, query={query!r}): {exc}") from exc
    latency = (time.perf_counter()-started)*1000
    if not isinstance(payload, dict) or not isinstance(payload.get("results"), list):
        raise RuntimeError(f"API 응답 형식 오류 ({url}, query={query!r}): results 배열이 없습니다")
    return payload, latency

def evaluate(config, base_url, timeout=10.0, score_threshold=None):
    positives, negatives = [], []
    for item in config.get("positive", []):
        payload, latency = call_search(base_url, item["query"], timeout); results = payload["results"]
        positives.append({"id": item["id"], "scenario": item["scenario"], "query": item["query"],
          "expected_evidence": item["expected_evidence"], "answerable": payload.get("answerable"),
          "latency_ms": round(latency, 3), "results": results, "metrics": score_positive(results, item["expected_evidence"])})
    for item in config.get("negative", []):
        payload, latency = call_search(base_url, item["query"], timeout); results = payload["results"]
        top1 = results[0].get("score") if results else None
        exceeds = None if score_threshold is None or top1 is None else float(top1) >= score_threshold
        negatives.append({"id": item["id"], "scenario": item.get("scenario"), "query": item["query"], "expected": item.get("expected"),
          "answerable": payload.get("answerable"), "latency_ms": round(latency, 3), "results": results,
          "metrics": {"top1_score": top1, "exceeds_score_threshold": exceeds}})
    grouped = defaultdict(list)
    for row in positives: grouped[row["scenario"]].append(row)
    scores = [float(r["metrics"]["top1_score"]) for r in negatives if r["metrics"]["top1_score"] is not None]
    known = [r for r in negatives if isinstance(r["answerable"], bool)]
    abstain = ({"count_with_answerable": len(known), "correct_abstain_count": sum(not r["answerable"] for r in known),
                "abstain_accuracy": sum(not r["answerable"] for r in known)/len(known)} if known else None)
    threshold = None
    if score_threshold is not None:
        eligible = [r for r in negatives if r["metrics"]["exceeds_score_threshold"] is not None]
        threshold = {"threshold": score_threshold, "count": len(eligible), "above_or_equal_count": sum(r["metrics"]["exceeds_score_threshold"] for r in eligible)}
    latencies = [r["latency_ms"] for r in positives + negatives]
    return {"meta": {"evaluated_at": datetime.now(timezone.utc).isoformat(), "base_url": base_url, "query_set": config.get("meta", {}), "score_threshold": score_threshold},
      "summary": {"positive": aggregate_positive(positives), "by_scenario": {k: aggregate_positive(v) for k,v in grouped.items()},
        "negative": {"count": len(negatives), "top1_score_distribution": {"count": len(scores), "min": min(scores) if scores else None,
          "median": statistics.median(scores) if scores else None, "mean": statistics.mean(scores) if scores else None,
          "p95": percentile(scores,.95), "max": max(scores) if scores else None}, "threshold_metrics": threshold, "answerable_abstain_metrics": abstain},
        "latency_ms": {"count": len(latencies), "mean": statistics.mean(latencies) if latencies else None, "p95": percentile(latencies,.95)}},
      "positive_queries": positives, "negative_queries": negatives}

def fmt(v): return "-" if v is None else f"{float(v):.3f}"
def render_summary(report):
    s=report["summary"]; p=s["positive"]; hits=sum(r["metrics"]["hit_at_5"] for r in report["positive_queries"])
    lines=["# LegalRAG Lab 검색 평가 요약","",f"- 실행 시각(UTC): `{report['meta']['evaluated_at']}`",f"- Base URL: `{report['meta']['base_url']}`",
      f"- 전체 Recall@5: **{fmt(p['recall_at_5'])}** ({hits}/{p['count']})",f"- 전체 MRR: **{fmt(p['mrr'])}**","","## 시나리오별 결과","",
      "| 시나리오 | 쿼리 수 | Recall@5 | MRR |","|---|---:|---:|---:|"]
    for name,row in s["by_scenario"].items(): lines.append(f"| {name} | {row['count']} | {fmt(row['recall_at_5'])} | {fmt(row['mrr'])} |")
    d=s["negative"]["top1_score_distribution"]
    lines += ["","## Negative 쿼리 top-1 점수 분포","","| 수 | 최소 | 중앙값 | 평균 | P95 | 최대 |","|---:|---:|---:|---:|---:|---:|",
      f"| {d['count']} | {fmt(d['min'])} | {fmt(d['median'])} | {fmt(d['mean'])} | {fmt(d['p95'])} | {fmt(d['max'])} |"]
    t=s["negative"]["threshold_metrics"]
    if t: lines += ["",f"- 점수 임계값 `{t['threshold']}` 이상: {t['above_or_equal_count']}/{t['count']}"]
    a=s["negative"]["answerable_abstain_metrics"]
    lines += ([f"- `answerable` 기반 abstain 정확도: {fmt(a['abstain_accuracy'])} ({a['correct_abstain_count']}/{a['count_with_answerable']})"] if a else ["","- `answerable` 필드가 없어 abstain 정확도는 계산하지 않음."])
    failures=[r for r in report["positive_queries"] if not r["metrics"]["hit_at_5"]]; lines += ["","## 실패 쿼리",""]
    if not failures: lines.append("실패 쿼리 없음.")
    for row in failures:
        lines += [f"### {row['id']} — {row['scenario']}","",f"> {row['query']}","","반환 상위 3개:",""]
        if not row["results"]: lines.append("- 결과 없음")
        for r in row["results"][:3]: lines.append(f"- {r.get('lawName','-')} {r.get('articleNo','-')} ({r.get('score','-')}) — {r.get('articleTitle','')}")
        lines.append("")
    l=s["latency_ms"]; lines += ["## 지연 시간","",f"- 평균: {fmt(l['mean'])} ms",f"- P95: {fmt(l['p95'])} ms",""]
    return "\n".join(lines)

def parse_args(argv=None):
    p=argparse.ArgumentParser(description="LegalRAG Lab 검색 평가"); p.add_argument("--base-url",default="http://localhost:8080")
    p.add_argument("--queries",type=Path,default=Path("queries.yaml")); p.add_argument("--out-dir",type=Path,default=Path("results"))
    p.add_argument("--score-threshold",type=float); p.add_argument("--timeout",type=float,default=10.0); return p.parse_args(argv)
def main(argv=None):
    args=parse_args(argv)
    try:
        with args.queries.open(encoding="utf-8") as f:
            config = yaml.safe_load(f) if yaml is not None else json.load(f)
        report=evaluate(config,args.base_url,args.timeout,args.score_threshold); args.out_dir.mkdir(parents=True,exist_ok=True)
        stamp=datetime.now().strftime("%Y%m%d_%H%M%S"); jp=args.out_dir/f"eval_{stamp}.json"; mp=args.out_dir/f"summary_{stamp}.md"
        jp.write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding="utf-8"); mp.write_text(render_summary(report),encoding="utf-8")
        print(f"완료: {jp}\n요약: {mp}\nRecall@5={report['summary']['positive']['recall_at_5']:.3f}, MRR={report['summary']['positive']['mrr']:.3f}"); return 0
    except (OSError, RuntimeError, ValueError, *((yaml.YAMLError,) if yaml is not None else ())) as exc: print(f"평가 실패: {exc}",file=sys.stderr); return 1
if __name__=="__main__": raise SystemExit(main())
