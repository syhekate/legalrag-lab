# LegalRAG Lab

생활 속 법률 질문을 국가법령정보센터 조문 원문으로 근거를 찾아 보여주는 검색 서비스입니다. 법령 수집(Python) → PostgreSQL+pgvector → Spring Boot 검색 API → Vue 검색 UI, 그리고 근거가 충분할 때 검색 조문만으로 요약하고 부족하면 답변을 보류하는 LLM 게이트와 자동 평가 하니스까지 포함합니다.

> ⚠️ **이 서비스는 법률상담을 대체하지 않습니다.** 검색 결과는 조문 원문 스니펫과 출처 링크일 뿐이며, 법적 판단이나 자문이 아닙니다. 실제 법률 문제는 변호사 등 전문가와 상담하세요.

## 데모 (75초)

![LegalRAG Lab 데모 — 생활어 검색부터 law.go.kr 원문 확인까지](docs/demo.gif)

고화질 버전: [docs/demo.mp4](docs/demo.mp4)

## 프로젝트 목적

"이런 상황이면 근로기준법 몇 조에 해당하나?" 같은 생활 질문에, 관련도 높은 법령 조문 원문과 출처(law.go.kr) 링크를 검색해 보여주는 것이 목표입니다. 기능 구현만이 아니라 **검색 품질을 골든 쿼리셋으로 실측하고, 실패를 분석하고, 개선 가설을 검증(채택/미채택)한 기록**을 함께 남기는 것이 이 저장소의 특징입니다.

## 측정 결과 (2026-07-15, 6개 법률 395개 조문 / 사람 검수 골든셋 v1.1.0)

| 단계 | Recall@5 | MRR | 비고 |
|---|---:|---:|---|
| mock 임베딩 (배관 검증) | 0.000 | 0.000 | 의미 검색 없음 — 예상값 |
| BGE-M3 dense 실연결 | 0.417 | 0.333 | 검수 전 라벨 기준 |
| + 법령명 prefix 임베딩 | 0.417 | 0.308 | **효과 중립 — 기록 후 유지** |
| + 골든셋 사람 검수 (v1.1.0) | **0.667** | **0.450** | 실패 원인의 절반이 라벨 누락이었음 |
| hybrid (pg_trgm) 실험 | 0.667 | 0.431 | **미채택** — A/B 스위치로만 보존 |
| answerability gate (Qwen) | — | — | **범위 밖 질문 abstain 6/6**, 검색 지연 ~64ms·게이트 ~5s |

남은 알려진 한계: 짧은 생활어 질의가 긴 조문의 표면 어휘("집" 등)에 끌려가는 오귀속 3건 — 항(項) 단위 청킹이 다음 개선 후보입니다.

## 아키텍처

```
                 ┌────────────────────┐
 국가법령정보센터 ──▶ │ ingestion (Python)  │
 DRF OpenAPI      │ fetch → parse → JSONL│
                 └──────────┬─────────┘
                            │ load (mock/openai embedding)
                            ▼
                 ┌────────────────────┐
                 │ Postgres + pgvector │
                 │  law / article      │
                 └──────────┬─────────┘
                            │ JdbcTemplate, cosine <=>
                            ▼
                 ┌────────────────────┐     ┌──────────────────────┐
                 │ Spring Boot API     │────▶│ 로컬 LLM (OpenAI 호환) │
                 │ POST /api/search    │◀────│ 판정 + 근거 요약       │
                 └──────────┬─────────┘     └──────────────────────┘
                            │ HTTP JSON
                ┌───────────┴───────────┐
                ▼                       ▼
        ┌──────────────┐        ┌──────────────┐
        │ Vue 검색 UI   │        │ eval 하니스    │
        │ (web/)       │        │ Recall@5·MRR  │
        └──────────────┘        └──────────────┘
```

- **ingestion/**: 법령명을 국가법령정보센터 DRF OpenAPI로 조회 → MST(법령일련번호) 해석 → 조문 전문 다운로드 → 조문/항/호 평탄화(flatten) → JSONL로 저장 → 임베딩 계산 후 pgvector에 적재.
- **api/**: Spring Boot 3 (Java 21). 검색 쿼리를 임베딩한 뒤 pgvector 코사인 거리(`<=>`)로 최근접 조문을 조회.
- **db/**: `pgvector/pgvector:pg16` 컨테이너. `law`(법령), `article`(조문, `embedding vector(1024)`) 두 테이블.

## 요구사항

- Docker + Docker Compose
- Python 3.11+ (venv 사용)
- JVM/Gradle 로컬 설치 불필요 — `scripts/gradle.sh`가 `gradle:8.10-jdk21` 이미지로 대신 실행합니다.
- (실 데이터 수집 시) [open.law.go.kr](https://open.law.go.kr) 계정 + OpenAPI 활용신청으로 발급받은 OC 값

## 실행 방법

### 1. DB 기동

```bash
docker compose up -d db
```

### 2. 조문 데이터 수집 (선택 — 커밋된 fixture로도 스모크 테스트 가능)

```bash
cd ingestion
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt

export LAWGO_OC=your-oc-id   # open.law.go.kr에서 발급
python -m legalrag_ingest fetch --law 근로기준법 --out labor_law.jsonl
```

`LAWGO_OC`가 설정되지 않으면 명확한 에러로 즉시 종료합니다 (테스트용 기본값 없음).

### 3. DB 적재 (mock 임베딩)

```bash
python -m legalrag_ingest load \
  --jsonl labor_law.jsonl \
  --db postgresql://legalrag:legalrag@localhost:5432/legalrag \
  --embedding-mode mock
```

`--embedding-mode openai --base-url http://localhost:8081` 로 실제 임베딩 서버(OpenAI 호환 `/v1/embeddings`, 예: bge-m3)에 연결할 수 있습니다. 사설망 주소는 기본값으로 두지 않으며, 항상 `--base-url` 또는 `legalrag.embedding.base-url` 설정으로 명시합니다.

### 4. API 실행

```bash
scripts/gradle.sh bootRun
```

기본 포트 8080. 주요 설정(`api/src/main/resources/application.yml`):

| 설정 | 기본값 | 환경변수 |
|---|---|---|
| `legalrag.embedding.mode` | `mock` | `LEGALRAG_EMBEDDING_MODE` |
| `legalrag.embedding.base-url` | `http://localhost:8081` | `LEGALRAG_EMBEDDING_BASE_URL` |
| `legalrag.search.mode` | `dense` | `LEGALRAG_SEARCH_MODE` |
| `legalrag.search.dense-weight` | `0.7` | `LEGALRAG_SEARCH_DENSE_WEIGHT` |
| `legalrag.llm.enabled` | `false` | `LEGALRAG_LLM_ENABLED` |
| `legalrag.llm.base-url` | `http://localhost:8082` | `LEGALRAG_LLM_BASE_URL` |
| `legalrag.llm.model` | `local` | `LEGALRAG_LLM_MODEL` |
| `legalrag.llm.timeout-ms` | `8000` | `LEGALRAG_LLM_TIMEOUT_MS` |
| `legalrag.llm.max-answer-chars` | `500` | `LEGALRAG_LLM_MAX_ANSWER_CHARS` |
| `spring.datasource.url` | `jdbc:postgresql://localhost:5432/legalrag` | `DB_URL` |
| `spring.datasource.username` | `legalrag` | `DB_USER` |
| `spring.datasource.password` | `legalrag` | `DB_PASSWORD` |

### 검색 모드

`LEGALRAG_SEARCH_MODE=dense`(기본값)는 pgvector 코사인 유사도만 사용합니다. `hybrid`는 코사인 유사도와 `pg_trgm`의 본문 키워드 유사도를 함께 계산하며, 응답의 `score`에는 두 신호를 합친 점수가 반환됩니다. `LEGALRAG_SEARCH_DENSE_WEIGHT`로 dense 신호의 가중치를 조절할 수 있고 기본값은 `0.7`입니다. 즉 hybrid 점수는 `dense_weight × cosine_similarity + (1 - dense_weight) × trgm_similarity`입니다.

### 답변 가능성 판정과 근거 요약

검색 점수만으로는 범위 밖 질문을 구분하기 어렵습니다. 측정된 코사인 점수 범위가 부정(범위 밖) 질문에서 `0.42–0.60`, 긍정 질문에서 `0.44–0.61`로 겹치기 때문입니다. `LEGALRAG_LLM_ENABLED=true`로 설정하면 검색 후 로컬 OpenAI 호환 LLM의 `/v1/chat/completions`를 한 번 호출해, 상위 조문에 질문에 답할 직접 근거가 있는지 판정하고 근거가 충분한 경우에만 짧은 요약을 생성합니다. 판정 정책은 **관련 조문은 있으나 직접 근거 없음 → `false`**입니다.

게이트가 활성화되면 응답에 `answerable` boolean이 포함됩니다. 선택 필드 `answer`는 검색 결과로 제공된 조문의 정보만 사용한 2~3문장 요약이며 조문을 `법령명 제N조` 형식으로 인용합니다. `answerable=false`이면 답변을 생성·전달하지 않고, 검색 결과가 없으면 LLM을 호출하지 않은 채 `false`를 반환합니다. 게이트가 비활성화되었거나 LLM 호출/응답 판정에 실패하면 두 필드를 생략하여 기존 클라이언트와의 호환성을 유지합니다. 실제 로컬 LLM 주소는 `LEGALRAG_LLM_BASE_URL`로 주입해야 합니다.

`answerable`은 검색 결과에 직접 근거가 있는지를 돕는 자동 판정일 뿐이며, **법률상담이나 변호사의 법적 판단을 대체하지 않습니다.**

### 5. 스모크 E2E 테스트

DB 기동 → 커밋된 fixture(`scripts/fixtures/labor_law_smoke.jsonl`) 적재 → API 빌드+실행 → 검색 호출 → 결과 검증 → 정리까지 한 번에:

```bash
scripts/smoke_e2e.sh
```

## API 예시

```bash
curl -X POST http://localhost:8080/api/search \
  -H 'Content-Type: application/json' \
  -d '{"query": "근로자의 정의가 궁금해요", "topK": 5}'
```

```json
{
  "query": "근로자의 정의가 궁금해요",
  "answerable": true,
  "answer": "근로기준법 제2조는 근로자를 임금을 목적으로 근로를 제공하는 사람으로 정의합니다. 이 요약은 해당 조문에 제시된 정의를 바탕으로 합니다.",
  "results": [
    {
      "lawName": "근로기준법",
      "articleNo": "2",
      "articleTitle": "정의",
      "snippet": "제2조(정의)\n① 이 법에서 사용하는 용어의 뜻은 다음과 같다. ...",
      "sourceUrl": "https://www.law.go.kr/법령/근로기준법/제2조",
      "score": 0.97
    }
  ]
}
```

(P1의 mock 임베딩 모드에서는 `score`가 의미론적 관련도를 반영하지 않습니다 — 배관 검증용입니다. 완전히 같은 텍스트를 질의하면 자기 자신에 대해 score ≈ 1.0이 나오는 성질만 보장합니다.) `answerable`과 `answer`는 위 설정으로 게이트를 활성화한 경우에만 포함될 수 있으며, `answerable=false`이면 `answer`는 포함되지 않습니다.

`query`가 비어 있으면 400 (Problem Detail)을 반환합니다.

## 데이터 출처·참고

"상황을 일상어로 설명하면 법령 조문 근거를 찾아준다"는 문제의식은 MiniLex 등 선행 법령 검색 서비스에서 영감을 받았으며, 본 저장소는 코드·데이터·UI·브랜드를 공유하지 않는 독립 구현입니다.

[국가법령정보센터 DRF OpenAPI](https://open.law.go.kr)의 `lawSearch.do` / `lawService.do` 엔드포인트를 사용합니다. 이용을 위해 open.law.go.kr에서 계정을 만들고 OpenAPI 활용신청 후 OC(기관코드) 값을 발급받아 `LAWGO_OC` 환경변수로 설정해야 합니다. API 키/OC 값은 코드에 커밋하지 않습니다.

## 테스트 방법

### ingestion (Python)

```bash
cd ingestion
source .venv/bin/activate
python -m unittest discover -s legalrag_ingest/tests -p "test_*.py"
```

### api (Spring Boot)

```bash
scripts/gradle.sh test
```

단위 테스트(`MockEmbeddingClientTest`)와 컨트롤러 테스트(`SearchControllerTest`, mocked service)는 항상 실행됩니다. `SearchIntegrationTest`는 `DB_URL` 환경변수가 없으면 자동으로 스킵됩니다. DB를 띄운 상태로 통합 테스트까지 돌리려면:

```bash
docker compose up -d db
DB_URL=jdbc:postgresql://localhost:5432/legalrag DB_USER=legalrag DB_PASSWORD=legalrag \
  scripts/gradle.sh test
```

## 검색 품질 평가 (eval/)

골든 쿼리셋(positive 12 · negative 6, 사람 검수 완료 v1.1.0)으로 Recall@5·MRR·abstain을 자동 측정합니다:

```bash
cd eval
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
.venv/bin/python run_eval.py --base-url http://localhost:8080 --queries queries.yaml --out-dir results/ --timeout 60
```

`results/summary_*.md`에 시나리오별 표와 실패 쿼리의 반환 top-3(디버깅용)가 생성됩니다. 라벨 변경 이력과 판정 근거는 별도 검수 기록으로 관리합니다.

## 웹 UI (web/)

```bash
cd web
npm install
npm run dev        # http://localhost:5173, /api → localhost:8080 프록시
VITE_MOCK=1 npm run dev   # 백엔드 없이 mock 데모
```

## 데모 시나리오 (30–60초)

1. `VITE_MOCK=0` 상태에서 예시 칩 "월급을 못 받았어요" 클릭 → 근로기준법 체불 조문 top-5 + 원문 링크
2. "전세 보증금을 안 돌려줘요" → 주택임대차보호법·전세사기 특별법 근거
3. 범위 밖 질문 "협의이혼 절차 알려줘" 입력 → **answerable=false 배너 (직접 근거 부족 안내)**
4. 결과 카드의 "원문 보기" → law.go.kr 원문 확인

## 로드맵

- ~~P1: 수직 슬라이스 (ingestion→pgvector→API)~~ ✅
- ~~P2: BGE-M3 실연결·평가 리포트·answerability gate~~ ✅
- ~~P3: Vue 검색 UI·Docker Compose·문서~~ ✅ (데모 녹화 제외)
- P4 (후보): 항 단위 청킹(오귀속 잔여 3건), 판례·행정규칙 확장, 한국어 형태소 full-text 하이브리드 재도전

---

## 리비전 이력

| 날짜 | 변경 요약 |
|---|---|
| 2026-07-15 | P1 vertical slice — ingestion CLI·pgvector 스키마·검색 API·mock-embedding E2E | 허니 설계·Sonnet 구현 |
| 2026-07-15 | P2·P3 — BGE-M3 실측, 골든셋 v1.1.0, hybrid 실험(미채택), answerability gate, Vue UI, 측정 결과 표 | Codex 구현·허니 검수 |
