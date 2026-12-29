# 화면 작업 지침

Thymeleaf 화면·공용 UI 키트·관리자 인증을 바꿀 때 읽는다. 업무 기능은 [기능 변경](development.md#기능-변경), 테스트 수준은 [테스트 범위](development.md#테스트-범위), 전체 검증은 [실행과 검증](development.md#실행과-검증), 검사기 변경은 [UI 검사기](../../../docs/quality-maintenance.md#ui-검사기)를 따른다.

## 파일 소유

키트 경로는 루트의 `platform/thymeleaf-kit/`, 앱 소유 경로는 `apps/scraping-platform/` 기준이다.

| 소유 | 경로 | 규칙 |
| --- | --- | --- |
| 키트 | `package.json`, `pnpm-lock.yaml`, `config/ui/`, `src/main/resources/static/ui/`, `src/main/resources/templates/ui/`, `src/main/resources/templates/error/`, `src/test/ui/` | 공통 원본 한 벌을 빌드 시 포함한다. 변경은 [키트 갱신](#키트-갱신)을 따른다. |
| 앱 | `src/main/resources/static/app/`, `src/main/resources/templates/app/`, `src/main/resources/templates/admin/` | 앱에서 고친다. 소비 앱의 메뉴·테마·화면은 이 경로에서 관리한다. |

- 키트 파일에 앱 URL을 넣지 않는다. 로그인·로그아웃·메뉴 경로는 `templates/app/`과 Kotlin에만 둔다.
- 기존 URL을 유지하는 앱은 `templates/app/` 파일과 Kotlin의 경로(`AdminSecurityConfig`, `AdminWebConfig`, `WebSecurityHeadersFilter`의 `ADMIN_ROOT`)만 바꾼다. 키트 파일을 고치지 않는다.

## 화면 추가

1. 업무 동작은 [기능 변경](development.md#기능-변경)에 따라 입력 포트에 둔다.
2. 컨트롤러는 `<bc>/adapter/inbound/web/<이름>PageController.kt`에 `@Controller`로 두고 입력 포트만 호출한다.
3. 뷰 모델은 `<bc>/adapter/inbound/web/view/`에 둔다. 도메인 객체를 템플릿에 넘기지 않는다. 생성자 인자가 6개를 넘으면 새 예외를 만들지 않고 [허용 예외](../../../docs/code-quality.md#허용-예외)의 개별 DTO 생성자 절차를 쓴다.
4. 템플릿은 `src/main/resources/templates/admin/<이름>.html`에 두고 아래 fragment로 구성한다. 메뉴는 `templates/app/nav.html`의 `items(current)`에 추가한다.
5. 변경 요청은 `method="post"`와 `th:action`을 쓴 폼으로 보낸다. 처리 뒤 `redirect:`로 응답하고 결과는 `RedirectAttributes`의 flash 속성 `notice`, `noticeError`로 넘겨 `notice` fragment로 표시한다.
6. 입력 검증은 `@Valid`와 `BindingResult`로 받고, 업무 예외는 같은 컨트롤러의 `@ExceptionHandler`에서 받아 flash 알림으로 바꾼다.
7. `<이름>PageControllerTest`를 [HTTP 입력 어댑터 방식](development.md#테스트-범위)으로 작성하고 `pageMockMvc(컨트롤러)`와 `renderedPage(경로, 스냅샷)`으로 렌더링 결과를 검증한다. 스냅샷 이름은 테스트마다 다르게 짓는다.
8. 스냅샷은 `build/rendered-ui/<스냅샷>.html`로 저장되어 `uiHtmlCheck`의 검사 대상이 된다. `renderedPage`를 쓰지 않고 렌더링한 HTML은 `saveRenderedPage(스냅샷, html)`로 저장한다.

| `ui/layout` fragment | 용도 |
| --- | --- |
| `head(title)` | meta, CSS 링크, 보안 체인을 거친 요청의 CSRF meta |
| `shell(current, content)` | 본문 바로가기, 상단 탐색과 본문 |
| `loginPanel(action)` | 로그인 폼과 실패·잠금·로그아웃 안내. 제출 경로는 `templates/app/login.html`이 넘긴다 |
| `notice(text, isError)` | 값이 있을 때만 알림 표시 |
| `badge(label, tone)` | 상태 배지. `tone`은 `success`, `warning`, `danger` |
| `emptyState(title, body)` | 빈 목록 |
| `errorPage(code, title, detail)` | 오류 화면 본문 |

- 키트의 `ui-` 클래스를 먼저 쓰고 앱 전용 스타일은 `static/app/`에 둔다. [공통 디자인 토큰](../../../docs/design.md)의 `--hl-*`와 `--ui-*` 별칭을 참조한다. 글꼴은 `--ui-font-*`로 지정하고 `--ui-accent`는 공통 동작 색을 유지한다.
- 1280px과 390px에서 페이지에 가로 스크롤이 없어야 한다. 표는 `ui-table-wrap` 안에 둔다.
- `fetch`가 필요한 페이지는 `static/app/`의 ES 모듈에서 `/ui/api.js`의 `requestJson`, `csrfHeaders`, `problemMessage`, `ApiError`를 import한다. CSRF 읽기와 오류 변환을 페이지마다 다시 만들지 않는다.

## 최근 요청

- [홈랩 어댑터](ddd-architecture.md#홈랩-어댑터)의 앱 전체 최근 300건 안에서 필터를 적용하고 한 쪽에 최대 20건을 보여 준다. 1040px 미만에서 요약 행과 전체 7열을 전환한다. 상세에서 돌아오면 필터·쪽·열 선택과 요청 링크 초점을 복구한다.
- 수신 응답과 처리 상태를 나란히 표시한다. 202는 접수이며 `STORED`만 저장 완료다. `RETRYING`은 서버가 자동으로 다시 시도하는 상태다. 이력을 새로고침해 확인하고 입력을 다시 보내지 않는다.
- 상세 JSON은 서버가 가린 문자열 그대로 표시한다. 4 KiB 초과·미기록·출력 없음과 조회 실패를 구분한다. [요청 목록과 상세](../src/main/resources/static/app/homelab-requests.js) · [응답과 상태 표시](../src/main/resources/static/app/homelab-request-view.js)

## 토큰 덮어쓰기

- 토큰 이름은 `static/ui/tokens.css`에서 확인하고 `static/app/theme.css`의 `:root`에서 `--*`와 `color-scheme`만 덮어쓴다. `tokens.css`를 고치지 않는다.
- 색은 `light-dark(밝은 값, 어두운 값)`으로 함께 지정한다. 어두운 화면만 쓰는 앱은 `color-scheme: dark`로 지정한다.
- 글꼴은 시스템 글꼴만 쓴다. 외부 글꼴과 CDN을 쓰지 않는다.

## 검사 규칙

### Thymeleaf 원본 규칙

`ThymeleafSourceRules`가 `src/main/resources/templates/**/*.html` 원본에 적용한다. 허용 목록을 두지 않는다. `data-th-*`는 `th:*`와 같게 검사한다.

| 규칙 ID | 위반 |
| --- | --- |
| `inline-style` | `style`, `th:style` 속성, `<style>` 요소 |
| `inline-script` | `src`·`th:src` 없는 `<script>`, `th:inline` 속성 |
| `event-handler` | `on*`, `th:on*` 속성 |
| `external-asset` | `<link>`, `<script>`의 `http:`, `https:`, `//` 주소 |
| `unescaped-output` | `th:utext`, 인라인 `[(...)]` |
| `post-without-th-action` | `method="post"`인 폼에 `th:action` 없음 |
| `missing-layout` | `ui/`, `app/` 밖의 템플릿이 `ui/layout :: head`를 쓰지 않음 |

### 린트와 게이트

모두 `./gradlew :apps:scraping-platform:build`의 `check`에 연결되고 파일을 수정하지 않는다. 검사 대상 템플릿이나 렌더링 결과가 0개이면 실패한다.

| 도구 | 대상 | 막는 것 |
| --- | --- | --- |
| ESLint | `static/**/*.js` | recommended 규칙, `eval`류, `innerHTML`·`outerHTML` 대입, `insertAdjacentHTML`, `document.write` |
| Prettier | JS, CSS, UI 설정, UI 테스트 | 포맷 위반. Thymeleaf HTML은 대상이 아니다 |
| Stylelint | `static/**/*.css` | `tokens.css`, `theme.css` 밖의 색·글꼴 직접 입력, `!important`, `@import`, 외부 `url()`. `theme.css`는 `:root`의 `--*`·`color-scheme`만 허용 |
| `node --test` | `api.js`, 린트 규칙 | 공용 JS 회귀, 각 린트 규칙이 위반을 잡는지 |
| JUnit + jsoup | `templates/**/*.html` 원본 | [Thymeleaf 원본 규칙](#thymeleaf-원본-규칙), `ui/`·`error/` 템플릿의 `/admin` 경로 |
| html-validate | `build/rendered-ui/**/*.html` | 구조 오류, label·alt 누락 |
| MockMvc | 페이지 응답 | 렌더링 실패, 로그인, CSRF, 헤더, 이스케이프 |
| JUnit | `config/ui/kit.sha256` | 키트 파일의 변경·누락·미등록 |

## 검증

```sh
./gradlew :apps:scraping-platform:uiCheck
./gradlew :apps:scraping-platform:pnpm_format
```

- `uiCheck`는 린트·포맷 확인·`node --test`를 실행하고, 전체 `test`로 만든 렌더링 결과를 html-validate로 검사한다.
- 포맷 위반은 `pnpm_format`으로 고치고 결과를 검토해 커밋한다. `uiCheck`는 파일을 고치지 않는다.
- Gradle이 [버전 카탈로그](../../../gradle/libs.versions.toml)의 Node와 pnpm을 내려받는다. 전역 설치본을 쓰지 않는다. [키트 변경 절차](../../../docs/quality-maintenance.md#ui-검사기)를 따른다.

### 어댑터 화면 오프라인 검사

`uiCheck`와 별도로 저장소 루트에서 실행한다. 처음에는 `./gradlew :apps:scraping-platform:nodeSetup`으로 Node를 준비한다. 그 뒤에는 네트워크와 로그인 없이 실행할 수 있다.

```sh
apps/scraping-platform/.gradle/nodejs/node-v24.*/bin/node apps/scraping-platform/src/test/browser/serve.mjs
```

출력된 127.0.0.1 주소를 브라우저에서 열고 **3건 통과**를 확인한다. 화면 테스트 `src/test/browser/homelab.test.js`는 실제 앱 스크립트와 메모리 응답을 사용해 상태 변경 응답 유실과 재조회, 독립 행 미리보기, 출력 취소와 암호 폐기를 확인한다. 실패하면 화면에 실패 조건이 표시된다. 검사 후 탭을 닫고 Ctrl+C로 로컬 서버를 종료한다.

## 관리자 자격과 닫힘 동작

| 경로 | 자격 설정됨 | 자격 미설정 |
| --- | --- | --- |
| `/admin/login` | 공개 | 403 |
| `/`, `/admin` | 미로그인이면 `/admin/login`으로 302, 로그인했으면 `/admin/adapters`로 302 | 403 |
| `/admin/**`, `/docs/**` | 미로그인이면 `/admin/login`으로 302 | 403 |
| `/api/**`, `/actuator/**`, `/ui/**`, `/app/**` | 보안 체인 없음 | 보안 체인 없음 |

- 과거 경로 `/admin/todos`와 하위 경로는 로그인한 관리자에게도 403을 반환한다. 이 앱에는 해당 컨트롤러와 화면을 등록하지 않는다. [할 일 화면 실행](../../../samples/architecture/README.md#실행)
- 자격은 환경변수 `ADMIN_USERNAME`, `ADMIN_PASSWORD`로 설정한다. 배포 설정은 [최초 워크로드 생성 설정](deployment.md#최초-워크로드-생성-설정)을 따른다.
- [중앙 로그인](../../../docs/central-login.md)을 켜면 비밀번호 대신 SMS로 로그인한다. 이 절의 비밀번호와 잠금 규칙은 껐을 때 적용한다. 보호할 경로와 권한은 같다.
- 둘 중 하나라도 비면 앱은 정상 기동하고 위 표의 닫힌 상태가 된다. 로그인 폼도 표시하지 않는다. 기본 계정을 만들지 않는다.
- `ADMIN_PASSWORD`는 `{bcrypt}...` 해시를 권장한다. 정확히 `{bcrypt}`로 시작하는 값만 해시로 보고, 그 밖의 값은 다른 `{id}` 접두사를 포함해 모두 평문으로 보아 기동 시 해시로 바꾼다.
- 평문 `ADMIN_PASSWORD`는 UTF-8로 72바이트까지 쓴다. 넘으면 앱은 정상 기동하고 위 표의 닫힌 상태가 된다. 72바이트보다 긴 비밀값은 `{bcrypt}` 해시로 넣는다.
- 닫힌 상태로 기동하면 이유(자격 미설정, 비밀번호 길이 초과)를 WARN 로그 한 줄로 남긴다. 값과 길이는 로그에 남기지 않는다. 화면이 403이면 이 로그부터 확인한다.
- 로그인 실패는 `/admin/login?error`로 보낸다. 앱 전체 기준 5회 실패하면 10분 동안 잠그고 `/admin/login?locked`로 보낸다. 로그아웃은 `POST /admin/logout` 뒤 `/admin/login?logout`이다.
- 세션 쿠키는 `http-only`, `same-site: lax`, cookie 추적만 쓴다. `prod`에서는 `secure`를 켜고 `server.forward-headers-strategy: native`를 유지한다.

## 응답 계약

헤더 값의 원본은 `WebSecurityHeadersFilter`다. CSP를 약화하지 않는다.

| 경로 | CSP | `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy` | `Cache-Control: no-store`, `Pragma: no-cache` |
| --- | --- | --- | --- |
| `/api`, `/api/**`, `/actuator`, `/actuator/**` | 없음 | 없음 | 없음 |
| `/docs/**` | 없음 | 있음 | 없음 |
| `/`, `/admin`, `/admin/**` | 있음 | 있음 | 있음 |
| 그 밖의 경로(화면, 정적 파일, HTML 404) | 있음 | 있음 | 없음 |

| 요청 | 응답 |
| --- | --- |
| `Accept`에 `text/html`을 명시한 `/api/` 밖의 없는 경로 | 404, HTML `error/404` |
| `Accept`가 `*/*`·JSON인 없는 경로, `/api/`로 시작하는 없는 경로 | 404, `application/problem+json` |
| 보안 체인의 403. 유효한 세션의 CSRF 누락과 세션 쿠키 없는 요청을 포함한다 | 브라우저에 `error/403` |
| 만료된 세션 쿠키로 보낸 CSRF 실패 요청 | `/admin/login`으로 302 |
| 화면 경로의 잘못된 UUID(400), 잘못된 메서드(405) | `application/problem+json`. 앱이 만든 링크로는 발생하지 않는다 |
| 화면 처리 중 처리되지 않은 예외 | 브라우저에 `error/5xx` |

## 키트 갱신

[공통 키트 유지보수](../../../docs/quality-maintenance.md#ui-검사기)를 따른다. 이 앱은 `thymeleaf-kit`을 선택하므로 빌드가 공통 리소스를 직접 포함한다. 앱에 키트 파일을 복사하지 않는다.

## 알려진 한계

- Spring Security의 기본 방화벽은 보안 체인과 무관하게 모든 요청에 적용된다. `;`, `//`, 인코딩된 `..`가 있는 비정상 URL과 `PROPFIND` 같은 표준이 아닌 HTTP 메서드는 `/api/**`에서도 400이 된다. 관리 경로의 경로 혼동 방어를 약화하지 않기 위해 유지한다.
- 실제 Traefik 뒤의 동작은 로컬 테스트로 확인할 수 없다. 운영 변경 후 로그인과 폼 제출로 확인한다.
