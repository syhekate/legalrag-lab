# LegalRAG Lab 검색 평가

## 목적

6개 한국 법률만 담긴 LegalRAG Lab 검색 API를 HTTP black box로 평가한다. 12개 positive 질의의 관련 조문 검색 성능과 6개 corpus 밖 negative 질의의 점수·abstain 동작, 호출 지연 시간을 재현 가능한 결과 파일로 남긴다.

## 설치와 실행

Python 3.14 기준이며 의존성은 `requests`, `PyYAML`뿐이다.

```bash
python3.14 -m venv .venv
.venv/bin/python -m pip install -r requirements.txt
.venv/bin/python run_eval.py --base-url http://localhost:8080 --queries queries.yaml --out-dir results/
```

선택적으로 `--score-threshold 0.7`, `--timeout 10`을 지정할 수 있다. API 호출 하나라도 실패하거나 응답에 `results` 배열이 없으면 오류를 stderr에 출력하고 종료 코드 1을 반환한다. 성공 시 전체 상세 JSON과 한국어 Markdown 요약을 `results/eval_<timestamp>.json`, `results/summary_<timestamp>.md`로 만든다.

## 지표

- **Recall@5**: 각 positive 질의에서 상위 5개 중 allow-list 법률·조문이 하나라도 있으면 1, 없으면 0이며 전체 평균을 보고한다.
- **MRR**: 처음 맞는 조문의 순위 `r`에 대해 `1/r`, 미적중이면 0으로 두고 평균한다.
- 법률명은 공백을 제거해 비교한다. 조문번호는 공백, 앞의 `제`, 뒤의 `조`를 제거하고 `3의2`와 `3-2`를 같은 번호로 본다.
- Negative는 top-1 점수 분포를 항상 기록한다. `--score-threshold`가 있으면 임계값 이상 건수를 추가한다. API가 boolean `answerable`을 반환하는 경우에만 `false`를 올바른 abstain으로 계산한다.

## `queries.yaml` 스키마

`meta`에는 버전·날짜·메모가 있다. `positive` 항목은 `id`, `scenario`, 자연어 `query`, 그리고 복수의 `{law, articles: [...]}`로 이루어진 `expected_evidence` allow-list를 가진다. `negative` 항목은 `expected: abstain`이며 6개 법률에 직접 답이 없는 질의다.

## ★사람 검수★ 절차

평가 라벨은 실행 전에 사람이 확정해야 한다.

1. `queries.yaml` 맨 위 경고와 각 confidence 주석을 확인한다.
2. 평가 기준일의 국가법령정보센터 원문에서 법률명, 조문번호, 질의와의 직접 관련성을 대조한다.
3. 특히 `confidence: 중간`인 라벨과 조건부 조문(벌칙, 소액보증금, 특별법상 피해자 정의)을 우선 검수한다.
4. 과도하게 넓거나 간접적인 조문은 제거하고 누락된 직접 근거는 추가한다.
5. 검수자가 라벨을 확정한 뒤에만 baseline 평가를 실행하고, 이후 query-set 버전을 올린다.

## 테스트

```bash
.venv/bin/python -m unittest -v test_run_eval.py
```
