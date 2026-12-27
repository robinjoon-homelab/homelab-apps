# 화면 흐름 앱

에이전트가 화면 흐름을 설계하고 화면을 그리는 앱이다. 흐름 그래프와 디자인 시스템을 먼저 완성해야 화면을 저장할 수 있다. 에이전트는 MCP 도구로 흐름을 고치고, 소유자 한 사람은 웹에서 흐름을 보고 댓글을 남긴다. 아직 운영에 배포하지 않는다.

- [도메인 결정](docs/domain.md): 규칙과 저장 방식을 그렇게 정한 이유
- [웹 화면](docs/frontend.md): 화면의 구조와 시안을 안전하게 그리는 방법
- [부품 모양의 허용 목록](look/README.md): 서버와 웹이 함께 읽는 태그, 속성, 스타일
- [API와 도구 계약](src/docs/asciidoc/index.adoc): 요청과 응답, 오류. 예시는 빌드할 때 테스트에서 만들어 `build/docs/asciidoc/index.html`에 넣는다.
- [작성 문법](src/main/resources/grammar): 에이전트가 `read`의 `grammar` 질문으로 읽는 원본

## 실행

JDK 25로 저장소 루트에서 실행한다. 테스트는 임시 PostgreSQL을 직접 띄우므로 준비할 것이 없다.

```sh
./gradlew :apps:flowbook:build
java -jar apps/flowbook/build/libs/application.jar
```

JAR를 실행하려면 [배포 준비](#배포-준비)의 환경변수가 필요하다. 서버 없이 웹 화면만 보려면 `apps/flowbook/frontend`에서 `pnpm install`과 `pnpm dev:fake`를 실행한다.

`/login`에서 로그인하고 로그아웃한다. 로그인하면 `/`로 간다. 화면을 보다가 로그인하러 갔으면 보던 화면으로 돌아간다.

## 배포 준비

### 데이터베이스

PostgreSQL에 빈 데이터베이스와 그 데이터베이스를 소유한 계정을 하나 만든다. 스키마는 앱이 시작할 때 Flyway로 만들고 올린다. 이미지도 데이터베이스에 저장하므로 따로 준비할 저장소가 없다.

### GitHub OAuth 앱

- 콜백 주소: `<PUBLIC_URL>/login/oauth2/code/github`. 로컬은 `http://localhost:8080/login/oauth2/code/github`다.
- Agent Docs와 주소가 다르므로 OAuth 앱을 따로 만든다.

### 환경변수

| 이름 | 값 | 없으면 |
| --- | --- | --- |
| `DB_URL` | PostgreSQL JDBC 주소 | 시작하지 않는다 |
| `DB_USERNAME`, `DB_PASSWORD` | 데이터베이스 계정 | 접속이 거절되면 시작하지 않는다 |
| `OWNER_LOGIN` | 들어올 수 있는 GitHub 계정 하나의 로그인 이름 | 시작하지 않는다 |
| `PUBLIC_URL` | 브라우저와 MCP 클라이언트가 쓰는 주소. 경로 없는 https 주소만 받고 http는 `localhost`에서만 쓸 수 있다. | `http://localhost:8080` |
| `GITHUB_CLIENT_ID` | GitHub OAuth 앱의 ID | 시작하지 않는다 |
| `GITHUB_CLIENT_SECRET` | GitHub OAuth 앱의 비밀 | 시작은 하지만 로그인이 실패한다 |
| `CLIENT_DOCUMENT_HOSTS` | 클라이언트 메타데이터 문서를 받아 올 호스트. 쉼표로 나눈다. | Claude Code와 Codex가 쓰는 `claude.ai,chatgpt.com` |
| `PORT` | 받을 포트 | 8080 |

### 상태 확인과 지표

- 상태 확인: 서비스 포트의 `/actuator/health`. 인증 없이 `UP`만 답한다.
- 지표: Kubernetes를 감지하면 별도 프로필 없이 내부 관리 포트 `9091`을 연다. 이 포트에서는 Alloy의 `GET /actuator/prometheus`만 인증 없이 허용한다. 하네스 워크로드에 `metrics`라는 이름의 포트로 선언하고 Service와 Ingress에는 연결하지 않는다.

### 주의할 점

운영에서는 `PUBLIC_URL`을 반드시 지정한다. 기본값 그대로 두면 MCP 클라이언트가 잘못된 주소로 가고, 실제 주소의 화면에서 보낸 승인, 로그아웃, 댓글을 모두 거절한다.

GitHub에서 계정 이름을 바꾸면 `OWNER_LOGIN`도 바로 바꾼다. 앱은 이름으로 소유자를 확인하므로, 놓은 이름을 다른 사람이 가져가면 그 사람이 들어올 수 있다.

## 에이전트 연결

MCP 클라이언트에 `<PUBLIC_URL>/mcp`를 등록하면 클라이언트가 브라우저에서 승인 화면을 연다. 소유자가 권한(읽기, 댓글, 편집)과 스페이스 범위를 골라 승인한다. 연결은 90일 뒤 끝난다. 그 전에 끝내려면 웹의 `연결`에서 회수한다.

`CLIENT_DOCUMENT_HOSTS`에 없는 호스트의 문서를 ID로 쓰는 클라이언트는 연결할 수 없다. 동적 등록을 쓰게 하거나 호스트를 추가한다.

## 이름 바꾸기

`flowbook`은 임시 이름이다. 배포하기 전에 바꾼다면 다음을 고친다. 클래스, 규칙, 설정, 도구 이름, 화면 문구에는 이 이름을 쓰지 않는다.

- 앱 디렉터리 `apps/flowbook`과 이 디렉터리의 안내 문서에 적힌 경로와 명령
- Kotlin 패키지 `xyz.robinjoon.flowbook`과 그 디렉터리(`src/main`, `src/test`)
- [앱 목록](../../delivery/apps.json)의 ID와 `imageRepository`
- 루트 [README](../../README.md)와 [AGENTS](../../AGENTS.md), [공통 디자인 토큰](../../docs/design.md), [빌드와 이미지 검증](../../docs/verification.md)의 링크와 명령

바꾼 뒤 저장소 루트에서 `git grep -n flowbook`에 남는 것이 없는지 본다.
