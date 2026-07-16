# LegalRAG Lab 웹

일상 언어로 질문하면 관련 대한민국 법령 조문을 찾아 보여주는 Vue 3 포트폴리오 UI입니다.

## 실행 방법

```bash
npm install
npm run dev
```

개발 서버의 `/api` 요청은 `http://localhost:8080` 백엔드로 프록시됩니다.

### Mock 모드

백엔드 없이 네 가지 예시 결과를 확인합니다. 이 모드에서는 실제 HTTP 요청이 발생하지 않습니다.

```bash
VITE_MOCK=1 npm run dev
```

또는 일반 개발 서버 주소에 `?mock=1`을 붙입니다(예: `http://localhost:5173/?mock=1`).

### 프로덕션 빌드

```bash
npm run build
```

## 백엔드 API

- `POST /api/search`
- 요청: `{"query":"월급을 못 받았어요","topK":5}` (topK 선택, 기본값 5)
- 응답: `{"query":"...","answerable":true,"answer":"근로기준법 제43조는 ...","results":[{"lawName":"근로기준법","articleNo":"43","articleTitle":"임금 지급","snippet":"...","sourceUrl":"https://www.law.go.kr/...","score":0.83}]}`
- 빈 검색어는 Spring problem-detail 형식의 400 응답을 반환합니다.
- 선택 필드 `answerable`이 `true`이면 근거 조문 배지를, `false`이면 경고와 흐리게 표시한 결과를 보여주며, 누락되거나 `null`이면 기존 결과 화면을 유지합니다.
- 선택 필드 `answer`는 검색된 조문만 근거로 생성한 2~3문장 요약이며, 값이 있으면 결과 목록 위에 표시합니다. `answerable=false`일 때는 생성하지 않으며 응답에서도 생략됩니다.
