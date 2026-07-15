# LegalRAG Lab

생활 속 법률 질문을 국가법령정보센터 조문 원문으로 근거를 찾아 보여주는 검색 서비스의 P1 수직 슬라이스(vertical slice)입니다.

> ⚠️ **이 서비스는 법률상담을 대체하지 않습니다.** 검색 결과는 조문 원문 스니펫과 출처 링크일 뿐이며, 법적 판단이나 자문이 아닙니다. 실제 법률 문제는 변호사 등 전문가와 상담하세요.

## 프로젝트 목적

"이런 상황이면 근로기준법 몇 조에 해당하나?" 같은 생활 질문에, 관련도 높은 법령 조문 원문과 출처(law.go.kr) 링크를 검색해 보여주는 것이 목표입니다. 지금 단계(P1)는 **파이프라인이 끝까지 연결되는지**를 검증하는 수직 슬라이스로, 임베딩은 의미 없는 목(mock) 벡터를 사용합니다 — 실제 검색 품질(semantic relevance)은 아직 검증 대상이 아닙니다.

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
                 ┌────────────────────┐
                 │ Spring Boot API     │
                 │ POST /api/search    │
                 └──────────┬─────────┘
                            │ HTTP JSON
                            ▼
                       (curl / 클라이언트)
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
| `spring.datasource.url` | `jdbc:postgresql://localhost:5432/legalrag` | `DB_URL` |
| `spring.datasource.username` | `legalrag` | `DB_USER` |
| `spring.datasource.password` | `legalrag` | `DB_PASSWORD` |

### 검색 모드

`LEGALRAG_SEARCH_MODE=dense`(기본값)는 pgvector 코사인 유사도만 사용합니다. `hybrid`는 코사인 유사도와 `pg_trgm`의 본문 키워드 유사도를 함께 계산하며, 응답의 `score`에는 두 신호를 합친 점수가 반환됩니다. `LEGALRAG_SEARCH_DENSE_WEIGHT`로 dense 신호의 가중치를 조절할 수 있고 기본값은 `0.7`입니다. 즉 hybrid 점수는 `dense_weight × cosine_similarity + (1 - dense_weight) × trgm_similarity`입니다.

### 답변 가능성 게이트

검색 점수만으로는 범위 밖 질문을 구분하기 어렵습니다. 측정된 코사인 점수 범위가 부정(범위 밖) 질문에서 `0.42–0.60`, 긍정 질문에서 `0.44–0.61`로 겹치기 때문입니다. `LEGALRAG_LLM_ENABLED=true`로 설정하면 검색 후 로컬 OpenAI 호환 LLM의 `/v1/chat/completions`를 호출해, 상위 조문에 질문에 답할 직접 근거가 있는지를 판정합니다. 판정 정책은 **관련 조문은 있으나 직접 근거 없음 → `false`**입니다.

게이트가 활성화되면 응답에 `answerable` boolean이 포함됩니다. 검색 결과가 없으면 LLM을 호출하지 않고 `false`를 반환합니다. 게이트가 비활성화되었거나 LLM 호출/응답 판정에 실패하면 이 필드를 생략하여 기존 클라이언트와의 호환성을 유지합니다. 실제 로컬 LLM 주소는 `LEGALRAG_LLM_BASE_URL`로 주입해야 합니다.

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

(P1의 mock 임베딩 모드에서는 `score`가 의미론적 관련도를 반영하지 않습니다 — 배관 검증용입니다. 완전히 같은 텍스트를 질의하면 자기 자신에 대해 score ≈ 1.0이 나오는 성질만 보장합니다.) `answerable`은 위 설정으로 게이트를 활성화한 경우에만 포함됩니다.

`query`가 비어 있으면 400 (Problem Detail)을 반환합니다.

## 데이터 출처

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

## 로드맵

- **P2**: BGE-M3 실연결 (`--embedding-mode openai`를 실제 서빙 엔드포인트로 검증), 검색 품질 평가 리포트
- **P3**: Vue 기반 검색 UI

---

## 리비전 이력

| 날짜 | 변경 요약 |
|---|---|
| 2026-07-15 | P1 vertical slice — ingestion CLI·pgvector 스키마·검색 API·mock-embedding E2E | 허니 설계·Sonnet 구현 |
