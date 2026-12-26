# 프런트엔드 아키텍처

웹 UI는 `frontend/`에 있다. 백엔드와 같은 헥사고날 구조를 따른다. 순수한 코어(도메인·애플리케이션)와 포트, 가장자리의 어댑터, 조립을 맡는 `config`로 나눈다. 백엔드의 [공통 아키텍처](../../../docs/architecture.md)와 [문서 업무 경계](ddd-architecture.md)를 함께 확인한다.

## 실행 환경

- Node 24 LTS(`engines`)와 pnpm 12.14.0(`packageManager`)을 쓴다. 의존성 버전은 `package.json`에 정확히 고정하고 `pnpm-lock.yaml`을 커밋한다.
- 로컬 corepack이 pnpm 12를 실행하지 못하면 `npx pnpm@12.14.0 <명령>`을 쓴다.
- 타입 검사는 TypeScript 7(`tsgo` 별칭 패키지)로 한다. `typescript` 6.0은 typescript-eslint와 dependency-cruiser 전용이다.
- 개발 서버는 `/api`, `/oauth2`, `/login/oauth2`, `/logout`, `/oauth/token`, `/mcp`, `/.well-known`을 `http://localhost:8080`으로 프록시한다. 서버가 `index.html`에 붙이는 페이지 CSP `font-src 'self' data:; connect-src 'self'`와 같은 정책에 HMR용 `ws://`만 더해 쓴다.
- 빌드 결과는 `frontend/dist/`다. `./gradlew :apps:agent-docs:build`가 Gradle이 내려받은 Node 24.21.0·pnpm 12.14.0으로 `pnpm check`(`frontendCheck` 태스크)를 실행하고 결과를 `application.jar`의 `static/`에 넣는다. 로컬에 Node 24가 없으면 `./gradlew :apps:agent-docs:frontendCheck`로 같은 검사를 실행한다.
- Spring Boot가 `/`에서 정적 파일로 제공하고, 화면 경로에는 `index.html`을 돌려준다. `assets/`의 해시 이름 파일은 1년 동안 캐시하고 나머지는 매번 다시 받는다. 배포 뒤 옛 `index.html`이 사라진 파일을 가리키지 않게 하기 위해서다.

## 패키지 배치

```text
src/domain/<area>/               순수 TypeScript: 타입, 불변식, 순수 함수
src/domain/shared/               영역 공용 값: Actor 표시, 상대 시간
src/application/<area>/          유스케이스(입력 포트)와 그 구현
src/application/<area>/ports/    출력 포트 인터페이스(Gateway)
src/application/shared/          공용 결과 타입, 공용 포트(ApiError, Clock)
src/adapters/inbound/ui/         React 화면·훅, 화면 흐름 편집기
src/adapters/outbound/http/      fetch 기반 게이트웨이(JSON 변환, CSRF, 오류 변환)
src/adapters/outbound/memory/    로컬 미리보기용 메모리 게이트웨이
src/config/                      조립 루트와 서비스 Provider
src/main.tsx                     진입점
```

영역은 `session`, `space`, `membership`, `document`, `thread`, `asset`, `search`, `inbox`, `activity`, `connection`, `navigation`이다. 화면 흐름의 모델과 규칙은 `domain/flow`에 있다. 문서 변경 알림(`documentEvents`)은 `document` 영역 안의 유스케이스·포트다. 접근 권한 값(`Permission`)과 판정 함수는 `domain/space/permission.ts`에 있다.

## 의존 규칙

`pnpm lint:arch`(dependency-cruiser, `.dependency-cruiser.cjs`)가 다음을 검사한다. 테스트 파일과 `src/test-support/`는 계층 규칙에서 제외하되 운영 코드가 이들을 참조하면 실패한다.

- `domain`은 `domain`만 import한다. npm 패키지, Node 내장 모듈, React, DOM, `window`·`localStorage`를 쓰지 않는다. 난수 같은 플랫폼 기능은 인자로 받는다.
- `application`은 `domain`과 `application`만 import한다. 한 영역은 다른 영역의 `application` 코드를 쓰지 않고 `application/shared`와 도메인 타입만 공유한다.
- `adapters/inbound/ui`는 `application`(유스케이스 타입·결과), `domain`(타입·순수 함수), `config/ServicesContext`만 쓴다. `adapters/outbound`를 직접 import하지 않는다.
- `adapters/outbound`는 `application/<area>/ports`와 `domain`만 쓴다. 유스케이스·UI·`config`를 참조하지 않는다. 한 영역의 어댑터는 그 영역의 포트와 `application/shared/ports`만 구현한다. `http`와 `memory` 그룹은 서로 참조하지 않는다.
- `config`와 `main.tsx`만 구현을 조립한다. 순환 의존과 해석할 수 없는 import는 금지한다.

UI는 `useServices()`로 받은 유스케이스만 호출한다. 게이트웨이는 UI에 노출하지 않는다.

## 조립

- `config/services.ts`의 `assembleServices`가 게이트웨이로 유스케이스를 만든다.
- 운영은 `config/httpServices.ts`(HTTP 게이트웨이)를 쓴다. `VITE_FAKE_API=true`(`pnpm dev:fake`)일 때만 `config/fakeServices.ts`를 동적으로 불러와 메모리 게이트웨이와 예제 데이터를 쓴다. 운영 빌드에는 메모리 어댑터가 들어가지 않는다.
- 브라우저 API(`fetch`, `document.cookie`, `EventSource`)는 `config`에서 어댑터에 주입한다.
- 멤버십은 `Services.memberships`(목록·초대·역할 변경·회수)로 쓰고 HTTP·메모리 조립 모두 `Gateways.memberships`를 넣는다. 메모리 회수도 행을 지우지 않고 회수 기록을 남긴다. 메모리 조립의 기본 세션은 사람 소유자이고 다른 사용자로 바꾸는 화면은 없다.
- 메모리 조립은 서버가 해야 하는 일을 성공으로 꾸미지 않는다. 메모리 저장소는 문서·스레드가 바뀔 때마다 문서별 변경 신호를 내고 `config`가 이를 문서 변경 알림에 연결한다.
- HTTP 경로는 HTTP 출력 어댑터만 만든다. 예를 들어 첨부 주소 `/api/assets/{id}/content`는 `HttpAssetGateway`가 만들고, 편집기는 유스케이스의 `contentUrl`만 쓴다. 문서 화면·댓글·이력은 문서 ID를 함께 넘겨 `/api/documents/{문서}/assets/{본문의 원래 ID}/content`를 쓴다. 다른 스페이스로 옮긴 문서의 첨부를 그 문서 기준으로 해석하기 위해서다. 본문·이력의 첨부 ID는 바꾸지 않는다. 정확한 요청·응답은 REST Docs가 원본이다.
- 서버는 저장된 본문이나 확정된 리비전이 참조하는 첨부만 준다. 열린 문서의 캔버스는 [SavedAssetScope](../frontend/src/adapters/inbound/ui/pages/document/SavedAssetScope.tsx)가 준 주소만 쓴다. 아직 받을 수 없는 첨부는 요청하지 않고 이미지 자리에 ‘저장이 끝나면 이미지가 보입니다.’를 보여 주며, 저장이 끝나면 그림으로 바꾼다. 받을 수 있는 첨부는 [저장 세션](../frontend/src/application/document/editorSession.ts)의 `servedAssets`가 정한다. 확정된 첨부는 본문에서 빠져도 남기고, 확정 전에 덮인 저장에만 있던 첨부는 뺀다. 문서를 열 때의 본문도 확정된 것으로 보되, `blockChanges`의 리비전이 문서 리비전보다 큰 블록은 아직 확정 전으로 본다. 저장 실패·충돌, 이미지 교체, 실행 취소·다시 실행에도 같은 규칙을 쓴다. 당시 리비전과 댓글의 첨부에는 이 규칙을 쓰지 않는다.

## 화면과 입력 복구

- [공통 디자인 토큰](../../../docs/design.md)을 [global.css](../frontend/src/adapters/inbound/ui/styles/global.css)에서 불러온다. 사용자 테마 선택을 유지한다. 폭이 1024px 미만이면 탐색을 대화상자로 연다. 열 때 안으로 초점을 옮기고 닫을 때 열었던 요소로 돌려준다.
- 문서는 보기 상태로 연다. 새 문서 대화상자가 넘기는 라우트 상태 `flowEdit`로 연 문서만 편집 상태로 열고, 그 상태를 읽은 뒤 지운다. 새 문서는 유형을 묻지 않고 화면 흐름 문서를 만든다.
- 문서 트리는 목록에 있는 문서의 경로로 만든다. 문서가 없는 상위 경로는 열 수 없는 폴더로 보이고, 펼치기·접기, 문서를 끌어 넣기, 하위 문서 만들기는 문서와 똑같이 동작한다.
- 즐겨찾기 버튼은 문서 상단 동작 줄에 있고 읽기 권한으로도 쓸 수 있다.
- 문서 상태와 저장 대기·저장 중·저장됨·실패·충돌을 구분한다. 저장 실패는 이유와 ‘다시 저장’을 문서 상단에 남긴다. 권한 상실 시 [입력 복사](../frontend/src/adapters/inbound/ui/pages/document/DocumentAccessBanner.tsx)를 제공한다. 자동 복사가 실패하면 문서 정보와 전체 블록 JSON을 읽기 전용 입력란에서 선택할 수 있게 한다.
- [충돌 화면](../frontend/src/adapters/inbound/ui/pages/document/ConflictPanel.tsx)은 문서 상단과 화면 목록 사이에 열고 기본 선택을 비워 둔다. 충돌한 블록과 순서를 모두 선택해야 ‘선택대로 저장’을 활성화한다. 양쪽의 일괄 선택도 즉시 저장하지 않는다. [저장 세션](../frontend/src/application/document/editorSession.ts)이 적용 직전 권한과 양쪽 내용을 다시 확인한다. 다시 바뀐 충돌에는 새 선택을 받고 이미 사라진 충돌에는 예전 선택을 적용하지 않는다.

## 문서 모델과 편집기 계약

- 화면은 화면 흐름 문서만 다룬다. 서버는 일반 문서를 없는 문서와 똑같이 404로 답한다. 응답에 흐름 블록이 아닌 블록이 있으면 추측해 덮어쓰지 않도록 읽기를 거절한다.
- 본문은 평평한 블록 목록이다. 블록 구성은 [화면 흐름 문서](#화면-흐름-문서)를 따른다.
- 블록 id는 서버 값을 그대로 보존한다. 새 블록만 `[a-z0-9]` 10자 id를 받는다.
- 댓글과 화면·상태·요소 설명의 인라인 텍스트는 GFM 인라인 마크다운이다. `domain/document/inline.ts`가 마크다운을 인라인 AST로 바꾸고 화면은 읽기 전용으로 그린다. 수식 `$...$`와 `$$...$$`는 원문을 저장하고 KaTeX로 보여 준다.
- 화면에서 다는 댓글은 문서나 블록 전체를 가리킨다. 글자 범위 앵커(`text`)는 에이전트가 구형 화면·요소에 달 수 있어 읽기만 한다. 앵커를 만들기 전에 대기 중인 저장을 먼저 보내고, 저장 결과가 성공일 때만 앵커를 만든다.
- 본문을 바꿀 때마다 전체 블록 목록을 마지막으로 받은 `baseVersion`과 함께 보낸다. 제목은 입력이 멈추고 0.8초 뒤 보낸다. 문서를 떠나면 마지막으로 저장에 성공한 버전을 담아 확정 전 입력을 리비전으로 확정하도록 요청한다. 서버는 그 버전과 작성자가 확정 전 입력과 맞을 때만 확정한다. 입력 즉시 세션을 '저장 대기'로 바꾸고, 저장되지 않은 내용(대기·저장 중·충돌·오류)이 있으면 페이지 이탈을 경고한다. 요청은 한 번에 하나씩 보내고 대기 중인 저장은 최신 내용 하나로 합친다.
- 저장·재저장은 `saved`·`conflict`·`error` 결과를 돌려준다. 저장을 전제로 하는 후속 동작(앵커 생성, 휴지통 이동, 성공 알림)은 `saved`일 때만 실행한다.
- 기준 버전이 낡아 저장이 거절되면(409) 응답의 현재 블록·버전을 새 기준으로 삼는다. 내 기준 이후 한쪽만 바꾼 블록은 바꾼 쪽을 따르고, 그사이 다른 쪽이 더한 블록은 지금 앞 블록 뒤에 둔 채 새 버전으로 다시 보낸다. 같은 블록을 양쪽이 다르게 바꿨거나 한쪽이 지운 블록을 다른 쪽이 고쳤으면, 입력을 유지하고 블록마다 내 입력·현재 내용을 고르게 한 뒤 병합 결과를 저장한다. 다시 보낸 뒤 사용자가 바꾸지 않은 블록만 화면에 반영한다.
- 메타데이터(제목·경로·상태·태그·담당)는 먼저 화면에 반영한다. 기준 버전이 낡아 거절되면 바꾸려는 필드를 다른 쪽이 바꾸지 않았을 때만 새 버전으로 다시 보내고, 그 밖의 거절은 마지막 저장값으로 되돌린다. 이미 쓰는 경로로 바꾸려다 거절되면 겹친 경로를 알려 주고, 경로 입력만 버려 다음 저장이 그 경로를 다시 보내지 않게 한다. 일반 문서가 차지한 경로는 목록에 보이지 않기 때문이다.
- 다른 창·에이전트의 변경 신호(SSE)를 받으면 저장·확정 없이 최신 문서를 읽어 기존 세션 순서(`chain`) 안에서 내 기준·내 입력·현재 내용을 3-way로 합친다. 같은 블록을 양쪽이 바꿨으면 위의 블록별 선택에 남긴다. 기존 충돌, 더 낡은 버전, 다른 문서의 응답은 덮어쓰지 않는다. 메타데이터 입력 중에도 신호가 입력과 원래 충돌 기준을 바꾸지 못한다. 댓글은 스레드 상태의 재조회 세대 보호를 따른다. 연속 신호는 하나로 합쳐 차례로 처리한다.
- 문서 이사는 대기 중인 메타·본문 저장이 성공한 뒤에만 목적 스페이스·경로를 고르게 하고, 보내기 직전에 다시 저장·확정을 확인한다. 성공하면 같은 문서 ID의 새 스페이스 주소로 다시 연다.
- PWA는 홈(`/`)에서 시작한다. 기존 `/m` 바로가기도 홈으로 이동한다.

## 권한과 열린 문서 보존

- 화면이 무엇을 보여 줄지는 REST 응답 최상위 `permission`(`read`·`comment`·`edit`·`owner`)으로 정한다. 스페이스는 `Space.permission`, 문서는 그 문서가 지금 있는 스페이스 기준의 `AgentDocument.permission`이다. 멤버십 역할 `MembershipRole`(`editor`·`commenter`)과 접근 권한 `Permission`은 다른 타입이고 서로 바꿔 쓰지 않는다. 편집자 역할이 곧 `edit` 권한은 아니다. 최종 판정은 서버가 한다.
- 모르는 권한 값은 `read`로 읽는다. 필드가 아예 없을 때만 예전처럼 전역 사람 소유자(`me.owner`)를 `owner`로 보고, 그 밖에는 `read`다. 회수로 권한을 잃은 상태(`null`)는 이 소유자 대체보다 우선한다. 쓰기 요청에는 읽기 전용인 `permission`을 다시 담지 않는다.
- `edit` 이상: 문서 만들기, 본문·메타 편집, 이동·이사, 휴지통 이동과 꺼내기, 이력 복원·블록 복원·리비전 이름, 수정 제안 결정, 모든 스레드 해결. `comment` 이상: 댓글·답글·반응·수정 제안, 자기가(사람으로) 연 스레드 해결. 이력 화면은 지금 문서의 권한을 쓰고 과거 리비전이 있던 스페이스를 근거로 쓰지 않는다.
- 새 스페이스와 스페이스 설정·멤버의 메뉴와 경로는 전역 사람 소유자에게만 보인다. 경로 보호는 보호한 화면이 데이터를 읽기 전에 판단한다. 영구 삭제도 소유자에게만 보인다. 로그인한 사람은 자기 에이전트 계정만 관리하고 연결을 승인한다. [계정별 권한과 이관](ddd-architecture.md#업무-규칙)을 따른다.
- 열린 문서가 권한 신호를 받으면 그 문서가 지금 있는 스페이스를 다시 읽고, 그 스페이스 응답의 권한만 `SpacePermissionsContext`로 사이드바와 공유한다. 강등되면 오래된 만들기·끌어 옮기기 컨트롤도 닫힌다. 다시 읽는 사이 문서가 다른 스페이스로 옮겨졌으면 공유하지 않으므로 예전 스페이스 권한이 새 스페이스 권한을 덮지 않는다. 문서 하나의 회수(`not_found`)는 그 문서만 닫고 스페이스 권한을 바꾸지 않는다.
- 문서 쓰기는 `DocumentEditorSession.setWritable`이 연다. 닫혀 있으면 로컬 입력은 계속 쌓이고 서버에는 아무것도 보내지 않는다. 대기 중인 저장·409 재시도·메타 저장과 그 409 재시도·이탈 확정은 실제로 보내기 직전에 게이트를 다시 확인한다. 충돌 해결은 시작할 때와 조회 결과를 적용하기 전에 다시 확인하고, 닫혔으면 기준과 충돌 목록을 바꾸지 않는다. 닫힌 뒤 끝난 응답이 실패해도 초안을 마지막 저장값으로 되돌리지 않고(메타 409면 기준도 바꾸지 않는다), 성공해도 기준 버전과 본문만 맞추며 그 뒤 입력을 덮지 않는다. `setWritable(true)`는 건너뛴 저장을 자동으로 다시 보내지 않고, 다음 입력·저장·확정이 평소처럼 보낸다.
- 문서 변경 알림의 `permission` 신호를 받으면 바로 쓰기를 닫는다. `edit` 이상으로 돌아와도 최신 문서를 다시 읽고 `refreshRemote()`로 새 기준과 충돌을 정리한 뒤에만 다시 연다. 충돌이 남으면 닫힌 채 해결 버튼만 연다. `revoked` 신호를 받으면 같은 순간에 `EventSource`를 닫아 재연결을 멈추고, 그 뒤의 신호는 무시한다. 늦게 도착한 예전 응답이 회수나 새 문서 상태를 덮지 않게 세대를 확인한다.
- 강등·회수, 열린 문서를 다시 읽다 받은 401·404 때문에 열린 편집 화면을 언마운트하지 않는다. 읽기 전용 배너와 입력 복사 버튼(제목·태그·경로 같은 메타와 전체 블록 JSON)을 남긴다. 이탈 확정과 언마운트 확정은 그때의 최신 권한과 `isWritable()`을 다시 본다.
- 성공적으로 연 문서 안에서만 `RetainedDocumentContext` 보호 경계를 둔다. 그 안의 조회(`useLoad`)가 받은 401은 로그인 화면으로 넘기지 않고 오류 상태로 남긴 채 문서 회수(`unauthenticated`)로 알린다. 회수 뒤에는 그 경계 안의 새 조회를 시작하지 않는다. 마지막 멤버십이 회수되어 로그인 허용이 없어진 사람은 새 조회에서 401과 로그인 안내를 받고, 이미 열린 초안은 화면에 남는다. 경계 밖 화면과 문서를 처음 열 때의 401은 지금처럼 로그인 화면으로, 404는 없는 문서 화면으로 간다. 새 문서 조회가 실패했을 때 예전 문서를 대신 보여 주지 않는다.

## 테스트 범위

[공통 테스트 기준](../../../docs/testing.md)에 따라 Vitest로 검증한다. 편집 권한은 [`canEdit` 판정 예시](../../../docs/testing.md#판정-예시)를 따른다.

| 대상 | 방식 |
| --- | --- |
| 도메인 | 순수 단위 테스트 |
| 유스케이스 | 데이터를 돌려주는 손으로 쓴 가짜 게이트웨이. 결과와 가짜 서버의 상태를 검증한다 |
| HTTP 어댑터 | `Response`를 돌려주는 가짜 `fetch`로 JSON 변환·오류 변환을 검증한다 |
| 화면 흐름 편집 | 모델 변환과 배치 계산은 node 환경의 단위 테스트, 화면 조작은 jsdom(`// @vitest-environment jsdom`) |
| 컴포넌트 | 휴지통 복원 후 메뉴, 댓글 초안과 초점 복귀, 저장 실패와 충돌 재선택, 권한 변경 후 입력 보존처럼 사용자가 확인할 수 있는 결과를 검증한다 |

종단 간(E2E) 테스트는 작성하지 않는다.

## 명령

`pnpm` 명령은 `apps/agent-docs/frontend/`, Gradle 명령은 저장소 루트에서 실행한다. Node·pnpm을 올릴 때는 [버전 카탈로그](../../../gradle/libs.versions.toml)와 [패키지 설정](../frontend/package.json)을 함께 갱신한다. Gradle의 설치는 `--frozen-lockfile`을 유지한다.

`frontend/`에서 실행한다.

```sh
pnpm install
pnpm dev          # 백엔드(8080)에 프록시하는 개발 서버
pnpm dev:fake     # 백엔드 없이 메모리 예제 데이터로 미리보기
pnpm test         # vitest run
pnpm lint         # ESLint(typescript-eslint strict, react-hooks) + Prettier 검사
pnpm lint:arch    # dependency-cruiser 계층 규칙
pnpm build        # tsgo 타입 검사 + vite build → dist/
pnpm check        # lint, lint:arch, test, build 전체
```

변경을 마치면 `pnpm check`를 통과시킨다. 검사 실패를 숨기려고 규칙·테스트를 약화하지 않는다.

## 화면 흐름 문서

- v4 보기 모드의 ‘테마 미리보기’는 읽기 권한으로도 쓸 수 있다. 선택한 테마는 같은 문서에서 화면·상태를 옮겨도 유지한다. ‘원본 (현재 문서)’을 고르거나 편집으로 전환하면 문서의 테마로 돌아간다. 미리보기는 저장하지 않으며 공유 링크·과거 리비전에 반영하지 않는다.
- 새 v4 문서는 [등록부](../../../platform/design-systems/registry.json)의 `documentTheme`로 시작한다. 편집 도구 모음에서 ‘문서 전체 테마’를 한 번 바꾸면 모든 화면과 상태에 적용된다. 하나의 편집 작업으로 실행 취소하거나 다시 실행할 수 있다.
- 기본 요소 16종, 공통 부품 11종과 기본 도형 6종은 테마를 바꿔도 같다. 기본 부품의 표준 색상과 반경, 원본에 일치하는 공통 토큰을 바꿔 그린다. 사용자가 바꾼 부품 구조·개별 색·고정 배치·그림·이미지 자산과 주석 주소는 보존한다.
- 구형 문서의 편집·테마 미리보기는 같은 버전의 v4 변환 결과를 사용한다. 보기로 돌아가면 원본을 복원한다. 첫 본문 변경부터 [쓰기 규칙](ddd-architecture.md#화면-흐름)에 따라 문서 테마를 저장하며 편집 중에는 해제할 수 없다.
- 각 축은 내용에 맞춤, 영역 채우기, 고정 px, 부모 비율 % 중에서 고른다. 크기 방식을 바꿔도 최소·최대 값은 보존한다. 양쪽 고정이나 비율 앵커가 크기를 결정하는 축을 직접 지정하면 시작 위치를 보존한다.
- 부품 코드는 격리한 프레임에 등록한다. 문서가 지정한 URL이나 임의 스크립트를 실행하지 않는다. 선택과 이동은 캔버스가 소유하며 미리보기에서 실제 앱의 저장·전송을 실행하지 않는다. 기존 문서가 참조하는 배포본을 제거하지 않는다.

- 새 디자인 문서는 `DesignFlowDocument`와 `DesignCanvas`로 연다. v4 보기·편집·댓글은 [화면 흐름 문서 기능 정의](https://agent-docs.homelab.robinjoon.xyz/s/agent-docs/d/0ba51928-bcf6-4719-b9de-6742b1818047)의 화면 버튼 줄, 기기 틀, 설명·속성 패널과 캔버스 선택 조작을 따른다. 기존 16종 문서는 `FlowDocument`에서 원본을 열며 전환한 뒤에도 기존 저장 블록 ID로 댓글과 당시 리비전을 조회한다.
- 공유 링크에는 화면·상태의 저장 블록 ID와 선택 레이어의 소유자·노드·인스턴스 경로를 담는다. 링크를 여는 사용자의 문서 권한을 적용한다.

- 기존 16종 형식의 `type: flow` 문서는 `flowSettings` 하나, 화면별 `flowScreen`과 뒤따르는 `flowElement` 목록으로 저장한다. 요소 순서가 겹침 순서다. 화면 ID와 블록 ID를 구분하고 삭제한 화면 번호를 재사용하지 않는다.
- `domain/flow`는 블록 변환, 틀·번호·이동, 배치·스냅·정렬, 경고와 댓글 대상 비교를 맡는다. 요소 비교에서는 위치 잠금과 묶음을 제외한다. 화면은 이름·진입 경로·설명·저장된 틀 값과 요소 ID별 추가·삭제·변경을 비교한다. 겹침 순서와 문서 기본 틀만 바꾼 경우는 변경으로 분류하지 않는다. `null` 틀은 실제 크기로 풀지 않고, `custom` 틀만 가로·세로를 함께 비교한다. 분류와 그때·지금 표시는 같은 `flowDifferences` 항목을 쓴다. 화면별 댓글 수는 당시 화면 ID를 우선하고, 이를 알 수 없을 때만 현재 블록 위치를 쓴다. 옮긴 요소의 댓글을 두 화면에 중복 집계하지 않는다.
- `FlowDocument`는 보기 모드로 열고 새로 만든 문서만 편집 모드로 연다. 변경은 `DocumentEditorSession.markEdited`와 `saveContent`로 전달하며 기존 쓰기 게이트·충돌·SSE를 적용한다. 화면·요소 댓글은 블록 앵커를 사용하고 과거 화면은 당시 리비전의 블록으로 읽는다.
- 메모리 미리보기에는 화면 흐름 문서 3개를 제공한다. 구형 문서 하나(화면 6개, 댓글 6개)와 v4 문서 둘이고, 문서가 없는 상위 경로도 들어 있다. UI에서 외부 AI를 호출하지 않는다.

- 캔버스 대조는 `dev:fake`의 `flowCase`·`flowUi` 예제 진입점을 쓴다. 운영 조립에서는 이 초기 상태를 읽지 않는다. 밝은 테마와 어두운 테마는 공통 CSS 토큰을 사용한다.
