# 웹 화면

에이전트가 만든 흐름을 사람이 보고, 눌러서 따라가 보고, 댓글을 남긴다. 그래프, 화면, 디자인 시스템을 고치는 기능은 없다. 코드는 [frontend/](../frontend)에 있다.

## 명령

Node 24와 pnpm 12를 쓴다. `frontend/`에서 실행한다. 로컬에 Node 24가 없으면 저장소 루트에서 `./gradlew :apps:flowbook:frontendCheck`로 같은 검사를 실행한다.

```sh
pnpm install
pnpm dev:fake     # 서버 없이 예제 데이터로 보기
pnpm dev          # 서버(8080)에 이어서 보기
pnpm check        # 린트, 계층 규칙, 테스트, 타입 검사와 빌드
```

- `dev:fake`의 주소에 `?fake=slow`, `fail`, `offline`, `signed-out`을 붙이면 불러오는 중, 서버 오류, 연결 끊김, 로그인 만료를 볼 수 있다.
- `pnpm dev`로 댓글을 쓰려면 서버의 `PUBLIC_URL`을 개발 서버 주소로 맞춘다. 서버는 `Origin`이 다른 쓰기 요청을 거절한다.
- 운영과 같은 보안 정책으로 예제를 보려면 `VITE_FAKE_API=true pnpm vite build --outDir <임시 폴더>`로 빌드하고 `pnpm vite preview --outDir <임시 폴더>`로 연다. 개발 서버에는 이 정책을 걸 수 없다.

## 구조

```text
src/domain/          흐름, 배치, 이동 따라가기, 모양 거르기. React와 DOM을 모른다.
src/application/     화면이 서버에 바라는 일(Backend)과 오류의 종류
src/adapters/inbound/ui/     React 화면
src/adapters/outbound/http/  웹 계약의 JSON 읽기, 보안 토큰, 304
src/config/          운영 조립
src/fake/            계약대로 답하는 가짜 서버와 예제
```

[계층 규칙](../frontend/.dependency-cruiser.cjs)은 `pnpm lint:arch`가 검사한다. 웹에는 보고 댓글을 남기는 일만 있어 화면과 서버 사이에 둘 업무 규칙이 없다. 그래서 유스케이스 계층을 두지 않고 화면이 `Backend` 포트를 바로 부른다.

가짜 서버는 `fetch` 자리에 들어가므로 HTTP 어댑터를 그대로 거친다. 진입점의 조건부 `import`로만 부르기 때문에 운영 빌드에는 들어가지 않는다.

## 시안 그리기

- **에이전트가 쓴 HTML과 CSS는 문서에 넣지 않는다.** `DOMParser`로 읽고, [허용 목록](../look/README.md)으로 거른 값에서 새 노드를 만든다. CSS도 허용한 규칙만 새로 써서 `CSSStyleSheet`로 만든다. 그래서 [서버의 정책](../src/main/kotlin/xyz/robinjoon/flowbook/config/WebPageConfig.kt)이 인라인 스타일과 스크립트를 허용하지 않아도 된다. 걸러낸 것이 있으면 부품 자리와 디자인 시스템 화면에 표시한다.
- **부품 하나가 Shadow DOM 호스트 하나다.** 부품의 모양과 스타일시트는 한 번만 만들어 함께 쓴다. 요소가 천 개일 수 있어 React 노드로 만들지 않는다.
- **시안은 앱의 글꼴과 색을 물려받지 않는다.** 바깥 그릇에서 상속을 끊는다. 앱의 CSS 변수는 끊을 수 없지만, 부품은 디자인 시스템에 있는 토큰만 부를 수 있어 읽지 못한다.
- **시안의 버튼은 그래프의 이동만 일으킨다.** 비활성이거나 처리 중인 부품은 눌러도 움직이지 않는다. 화면의 요소로 갈 수 없는 이동은 시안 아래에 따로 보여 준다.

## 자리와 주소

노드, 요소, 버전은 주소의 검색 값에 둔다. 링크로 같은 곳을 열 수 있다. 지나온 길은 방문 기록에 두어 브라우저의 뒤로 가기와 함께 움직인다. 팝업으로만 열리는 화면을 링크로 바로 열면 그 팝업을 여는 화면을 아래에 깐다.

화면 주소를 더하면 [WebPageConfig](../src/main/kotlin/xyz/robinjoon/flowbook/config/WebPageConfig.kt)의 목록에도 더한다. 서버가 모르는 주소는 새로 고칠 때 404가 된다.

## 새 내용 확인

탭이 보이는 동안 15초마다 흐름과 댓글이 바뀌었는지 묻는다. 바뀌지 않았으면 시안을 다시 그리지 않는다. 확인하지 못하면 보던 것을 남기고 위에 알린다. 로그인이 끝나도 쓰던 댓글은 화면에 남고, 새 탭에서 로그인한 뒤 이어서 보낼 수 있다. 예전 버전은 바뀌지 않으므로 다시 묻지 않는다.

## 테스트

[공통 기준](../../../docs/testing.md)을 따른다. 도메인은 DOM 없이, 부품 그리기와 화면은 jsdom에서 검증한다. 화면 테스트는 가짜 서버와 HTTP 어댑터를 그대로 쓴다. jsdom에는 배치 계산이 없으므로 크기와 겹침은 브라우저에서 직접 본다.
