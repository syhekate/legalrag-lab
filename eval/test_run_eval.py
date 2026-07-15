import contextlib, io, json, tempfile, unittest
from pathlib import Path
from unittest.mock import patch
import requests
import run_eval

def article(law,no,score):
    return {"lawName":law,"articleNo":no,"articleTitle":"제목","snippet":"내용","sourceUrl":"http://localhost/source","score":score}

class FakeResponse:
    def __init__(self,payload,status=200): self.payload,self.status_code=payload,status
    def raise_for_status(self):
        if self.status_code >= 400: raise requests.HTTPError(str(self.status_code))
    def json(self): return self.payload

def canned_post(url,json,timeout):
    q=json["query"]
    if q=="rank2": results=[article("기타법","1",.9),article("주택 임대차 보호법","제3-2조",.8)]
    elif q=="miss": results=[article("기타법",str(i),.5-i/100) for i in range(1,6)]
    elif q.startswith("neg"): return FakeResponse({"query":q,"results":[article("기타법","1",.2)],"answerable":False})
    else: results=[article("근로기준법","43",.95)]
    return FakeResponse({"query":q,"results":results})

class MetricTests(unittest.TestCase):
    def test_hit_rr_and_article_normalization(self):
        evidence=[{"law":"주택임대차보호법","articles":["3의2"]}]
        results=[article("기타법","1",.9),article("주택 임대차 보호법","제3-2조",.8)]
        self.assertEqual(run_eval.score_positive(results,evidence),{"hit_at_5":1,"first_relevant_rank":2,"reciprocal_rank":.5})
    def test_aggregation_math(self):
        rows=[{"metrics":{"hit_at_5":1,"reciprocal_rank":1.0}},{"metrics":{"hit_at_5":1,"reciprocal_rank":.5}},{"metrics":{"hit_at_5":0,"reciprocal_rank":0.0}}]
        got=run_eval.aggregate_positive(rows); self.assertAlmostEqual(got["recall_at_5"],2/3); self.assertAlmostEqual(got["mrr"],.5)
    def test_failure_reporting_contains_top_three(self):
        report={"meta":{"evaluated_at":"now","base_url":"http://localhost"},"summary":{"positive":{"count":1,"recall_at_5":0,"mrr":0},"by_scenario":{"테스트":{"count":1,"recall_at_5":0,"mrr":0}},"negative":{"top1_score_distribution":{"count":0,"min":None,"median":None,"mean":None,"p95":None,"max":None},"threshold_metrics":None,"answerable_abstain_metrics":None},"latency_ms":{"mean":1,"p95":1}},"positive_queries":[{"id":"fail_1","scenario":"테스트","query":"실패 질의","metrics":{"hit_at_5":0},"results":[article("법A","1",.9),article("법B","2",.8),article("법C","3",.7),article("법D","4",.6)]}]}
        md=run_eval.render_summary(report); self.assertIn("실패 질의",md); self.assertIn("법A 1",md); self.assertIn("법C 3",md); self.assertNotIn("법D 4",md)

class BlackBoxCallTests(unittest.TestCase):
    @patch("run_eval.requests.post",side_effect=canned_post)
    def test_evaluate_metric_and_scenario_aggregation(self,_):
        config={"positive":[{"id":"a","scenario":"S","query":"hit","expected_evidence":[{"law":"근로기준법","articles":["43"]}]},{"id":"b","scenario":"S","query":"rank2","expected_evidence":[{"law":"주택임대차보호법","articles":["3의2"]}]},{"id":"c","scenario":"T","query":"miss","expected_evidence":[{"law":"근로기준법","articles":["43"]}]}],"negative":[]}
        report=run_eval.evaluate(config,"http://localhost:8080"); self.assertAlmostEqual(report["summary"]["positive"]["recall_at_5"],2/3); self.assertAlmostEqual(report["summary"]["positive"]["mrr"],.5); self.assertEqual(report["summary"]["by_scenario"]["S"]["recall_at_5"],1)
    def test_connection_error_is_clean_and_nonzero(self):
        config={"meta":{},"positive":[{"id":"x","scenario":"S","query":"q","expected_evidence":[]}],"negative":[]}
        with tempfile.TemporaryDirectory() as td:
            query=Path(td)/"q.yaml"; query.write_text(json.dumps(config,ensure_ascii=False),encoding="utf-8"); err=io.StringIO()
            with patch("run_eval.requests.post",side_effect=requests.ConnectionError("연결 거부")),contextlib.redirect_stderr(err): code=run_eval.main(["--base-url","http://localhost:1","--queries",str(query),"--out-dir",str(Path(td)/"out")])
            self.assertEqual(code,1); self.assertIn("평가 실패: API 호출 실패",err.getvalue()); self.assertNotIn("Traceback",err.getvalue())

if __name__=="__main__": unittest.main()
