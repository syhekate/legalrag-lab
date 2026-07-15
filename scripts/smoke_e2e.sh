#!/usr/bin/env bash
# End-to-end smoke test:
#   1. docker compose up -d db, wait for healthy
#   2. python venv + ingest the committed fixture JSONL (mock embeddings)
#   3. build the api jar via scripts/gradle.sh, run it with `docker run --network host`
#   4. POST /api/search with the exact embedding input of one ingested article
#   5. assert that article's article_no is rank 1
#   6. tear down (kill api container, compose down)
#
# Exits nonzero on any failure.
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

FIXTURE_JSONL="$SCRIPT_DIR/fixtures/labor_law_smoke.jsonl"
DB_DSN="postgresql://legalrag:legalrag@localhost:5432/legalrag"
API_CONTAINER_NAME="legalrag-api-smoke"
API_PORT=8080
API_HEALTH_URL="http://localhost:${API_PORT}/api/search"

# The law-name line mirrors ingestion's embedding input, preserving the mock
# embedding's exact-match score of 1.0 for this smoke-test query.
QUERY_TEXT='근로기준법
제2조(정의)
① 이 법에서 사용하는 용어의 뜻은 다음과 같다. <개정 2018.3.20, 2019.1.15, 2020.5.26>
1.  "근로자"란 직업의 종류와 관계없이 임금을 목적으로 사업이나 사업장에 근로를 제공하는 사람을 말한다.
2.  "사용자"란 사업주 또는 사업 경영 담당자, 그 밖에 근로자에 관한 사항에 대하여 사업주를 위하여 행위하는 자를 말한다.
3.  "근로"란 정신노동과 육체노동을 말한다.
4.  "근로계약"이란 근로자가 사용자에게 근로를 제공하고 사용자는 이에 대하여 임금을 지급하는 것을 목적으로 체결된 계약을 말한다.
5.  "임금"이란 사용자가 근로의 대가로 근로자에게 임금, 봉급, 그 밖에 어떠한 명칭으로든지 지급하는 모든 금품을 말한다.
6.  "평균임금"이란 이를 산정하여야 할 사유가 발생한 날 이전 3개월 동안에 그 근로자에게 지급된 임금의 총액을 그 기간의 총일수로 나눈 금액을 말한다. 근로자가 취업한 후 3개월 미만인 경우도 이에 준한다.
7.  "1주"란 휴일을 포함한 7일을 말한다.
8.  "소정(所定)근로시간"이란 제50조, 제69조 본문 또는 「산업안전보건법」 제139조제1항에 따른 근로시간의 범위에서 근로자와 사용자 사이에 정한 근로시간을 말한다.
9.  "단시간근로자"란 1주 동안의 소정근로시간이 그 사업장에서 같은 종류의 업무에 종사하는 통상 근로자의 1주 동안의 소정근로시간에 비하여 짧은 근로자를 말한다.
② 제1항제6호에 따라 산출된 금액이 그 근로자의 통상임금보다 적으면 그 통상임금액을 평균임금으로 한다.'
EXPECTED_ARTICLE_NO="2"

FAIL=0
API_CID=""

cleanup() {
	echo "[smoke] 정리 중..."
	if [ -n "$API_CID" ]; then
		docker rm -f "$API_CID" >/dev/null 2>&1 || true
	fi
	docker rm -f "$API_CONTAINER_NAME" >/dev/null 2>&1 || true
	(cd "$REPO_ROOT" && docker compose down >/dev/null 2>&1) || true
}
trap cleanup EXIT

fail() {
	echo "[smoke] FAIL: $1" >&2
	FAIL=1
}

echo "[smoke] 1/6 db 기동..."
(cd "$REPO_ROOT" && docker compose up -d db) || { fail "docker compose up 실패"; exit 1; }

echo "[smoke] db healthy 대기..."
for i in $(seq 1 60); do
	status="$(docker inspect --format '{{.State.Health.Status}}' legalrag-db 2>/dev/null || echo "")"
	if [ "$status" = "healthy" ]; then
		break
	fi
	sleep 1
done
if [ "$status" != "healthy" ]; then
	fail "db가 healthy 상태가 되지 않음"
	exit 1
fi

echo "[smoke] 2/6 python venv 준비 + ingest..."
cd "$REPO_ROOT/ingestion"
if [ ! -d .venv ]; then
	python3 -m venv .venv
fi
source .venv/bin/activate
pip install -q -r requirements.txt

python -m legalrag_ingest load --jsonl "$FIXTURE_JSONL" --db "$DB_DSN" --embedding-mode mock \
	|| { fail "ingest load 실패"; exit 1; }
deactivate
cd "$REPO_ROOT"

echo "[smoke] 3/6 api jar 빌드..."
scripts/gradle.sh bootJar || { fail "gradle bootJar 실패"; exit 1; }

JAR_PATH="$(find "$REPO_ROOT/api/build/libs" -name '*.jar' ! -name '*plain*' | head -n1)"
if [ -z "$JAR_PATH" ]; then
	fail "빌드된 jar를 찾을 수 없음"
	exit 1
fi
echo "[smoke] jar: $JAR_PATH"

echo "[smoke] 4/6 api 컨테이너 기동..."
# NOTE: --network host does NOT forward to the real macOS host under Docker
# Desktop (it only joins the Docker Desktop VM's netns), so `curl` running
# on the host could never reach it. Instead, attach to the same compose
# network as `db` (reachable at hostname `db`) and publish 8080 with -p so
# the host-side curl below can reach it.
docker rm -f "$API_CONTAINER_NAME" >/dev/null 2>&1 || true
API_CID="$(docker run -d --rm --name "$API_CONTAINER_NAME" \
	--network legalrag-net \
	-p "${API_PORT}:${API_PORT}" \
	-e DB_URL="jdbc:postgresql://db:5432/legalrag" \
	-e DB_USER="legalrag" \
	-e DB_PASSWORD="legalrag" \
	-e SERVER_PORT="$API_PORT" \
	-v "$JAR_PATH":/app.jar:ro \
	eclipse-temurin:21-jre java -jar /app.jar)"

echo "[smoke] api health 대기..."
UP=0
for i in $(seq 1 60); do
	if curl -s -o /dev/null -w '%{http_code}' -X POST "$API_HEALTH_URL" \
		-H 'Content-Type: application/json' -d '{"query":"ping"}' 2>/dev/null | grep -q '^2'; then
		UP=1
		break
	fi
	sleep 2
done
if [ "$UP" -ne 1 ]; then
	fail "api가 기동하지 않음 (60회 재시도 실패)"
	echo "[smoke] --- api 컨테이너 로그 ---"
	docker logs "$API_CONTAINER_NAME" 2>&1 | tail -80
	exit 1
fi

echo "[smoke] 5/6 검색 API 호출..."
PAYLOAD="$(python3 -c "
import json, sys
print(json.dumps({'query': sys.argv[1], 'topK': 5}))
" "$QUERY_TEXT")"

RESPONSE="$(curl -s -X POST "$API_HEALTH_URL" -H 'Content-Type: application/json' -d "$PAYLOAD")"
echo "[smoke] response: $RESPONSE"

TOP_ARTICLE_NO="$(python3 -c "
import json, sys
try:
    data = json.loads(sys.argv[1])
    print(data['results'][0]['articleNo'])
except Exception:
    print('')
" "$RESPONSE")"

echo "[smoke] 6/6 검증..."
if [ "$TOP_ARTICLE_NO" = "$EXPECTED_ARTICLE_NO" ]; then
	echo "[smoke] PASS: top-1 article_no == $EXPECTED_ARTICLE_NO"
else
	fail "top-1 article_no 불일치: got='$TOP_ARTICLE_NO' expected='$EXPECTED_ARTICLE_NO'"
fi

if [ "$FAIL" -ne 0 ]; then
	echo "[smoke] FAIL"
	exit 1
fi
echo "[smoke] PASS"
exit 0
