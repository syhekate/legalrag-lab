"""Fixture-based parsing tests: 조문/항/호 flattening, incl. 제2조 nesting."""
import json
import os
import unittest

from legalrag_ingest.parse import parse_articles, parse_law_header, resolve_mst

FIXTURES = os.path.join(os.path.dirname(__file__), "fixtures")


def _load_fixture(name: str) -> dict:
    with open(os.path.join(FIXTURES, name), encoding="utf-8") as f:
        return json.load(f)


class ParseLawHeaderTest(unittest.TestCase):
    def test_header_fields(self):
        law_json = _load_fixture("labor_law_sample.json")
        header = parse_law_header(law_json)
        self.assertEqual(header.law_name, "근로기준법")
        self.assertEqual(header.mst, "0018722024102220520")
        self.assertEqual(header.promulgation_no, "20520")
        self.assertEqual(header.effective_date, "2025-10-23")
        self.assertTrue(header.source_url.startswith("https://www.law.go.kr/법령/근로기준법"))


class ParseArticlesTest(unittest.TestCase):
    def setUp(self):
        self.law_json = _load_fixture("labor_law_sample.json")
        self.articles = parse_articles(self.law_json)
        self.by_no = {a.article_no: a for a in self.articles}

    def test_article_count_excludes_non_article_entries(self):
        # fixture has 6 entries with 조문여부 == "조문" (제1조/2/3/6/7/43-2)
        self.assertEqual(len(self.articles), 6)

    def test_simple_article_no_hang(self):
        art = self.by_no["1"]
        self.assertEqual(art.article_title, "목적")
        self.assertIn("근로조건의 기준을 정함으로써", art.content)
        self.assertEqual(art.source_url, "https://www.law.go.kr/법령/근로기준법/제1조")

    def test_article_2_flattens_hang_and_ho(self):
        art = self.by_no["2"]
        self.assertEqual(art.article_title, "정의")
        # heading line present
        self.assertIn("제2조(정의)", art.content)
        # 항내용 present
        self.assertIn("이 법에서 사용하는 용어의 뜻은 다음과 같다", art.content)
        # nested 호내용 present for multiple 호 entries
        self.assertIn('"근로자"란 직업의 종류와 관계없이', art.content)
        self.assertIn('"단시간근로자"란 1주 동안의', art.content)
        # second 항 (no 호 children) present too
        self.assertIn("제1항제6호에 따라 산출된 금액이", art.content)

    def test_branch_article_no_and_url(self):
        art = self.by_no["43-2"]
        self.assertEqual(art.article_title, "체불사업주 명단 공개")
        self.assertEqual(art.source_url, "https://www.law.go.kr/법령/근로기준법/제43조의2")

    def test_non_article_entries_excluded(self):
        # 조문여부 == "전문" (e.g. chapter heading) must not appear
        self.assertNotIn("4", self.by_no)  # not present in trimmed fixture at all
        for art in self.articles:
            self.assertNotEqual(art.content.strip(), "제1장 총칙".strip())


class ResolveMstTest(unittest.TestCase):
    def test_prefers_current_entry(self):
        search_json = {
            "LawSearch": {
                "law": [
                    {"법령일련번호": "111111", "현행연혁코드": "연혁"},
                    {"법령일련번호": "222222", "현행연혁코드": "현행"},
                ]
            }
        }
        self.assertEqual(resolve_mst(search_json), "222222")

    def test_falls_back_to_first_when_no_current(self):
        search_json = {"LawSearch": {"law": [{"법령일련번호": "333333", "현행연혁코드": "연혁"}]}}
        self.assertEqual(resolve_mst(search_json), "333333")

    def test_single_law_object_not_list(self):
        # DRF API collapses single-hit "law" to a bare object, not a 1-item list
        search_json = {"LawSearch": {"law": {"법령일련번호": "444444", "현행연혁코드": "현행"}}}
        self.assertEqual(resolve_mst(search_json), "444444")

    def test_raises_on_empty_result(self):
        with self.assertRaises(ValueError):
            resolve_mst({"LawSearch": {"law": []}})


if __name__ == "__main__":
    unittest.main()


class TestListValuedContentFields(unittest.TestCase):
    """Real lawService.do responses can deliver 항내용/호내용/목내용 as a list
    of strings (observed 2026-07-15 on 근로기준법 MST 265959)."""

    def test_hang_content_as_list(self):
        law_json = {
            "법령": {
                "기본정보": {"법령명_한글": "테스트법"},
                "조문": {
                    "조문단위": [
                        {
                            "조문여부": "조문",
                            "조문번호": "1",
                            "조문제목": "목적",
                            "조문내용": ["제1조(목적)", "이 법은 테스트를 목적으로 한다."],
                            "항": [
                                {
                                    "항내용": ["① 첫째 줄", "둘째 줄"],
                                    "호": [
                                        {"호내용": ["1. 가나", "다라"], "목": ["가. 목텍스트"]}
                                    ],
                                }
                            ],
                        }
                    ]
                },
            }
        }
        articles = parse_articles(law_json)
        self.assertEqual(len(articles), 1)
        content = articles[0].content
        for expected in ("제1조(목적)", "① 첫째 줄", "둘째 줄", "1. 가나", "다라", "가. 목텍스트"):
            self.assertIn(expected, content)
