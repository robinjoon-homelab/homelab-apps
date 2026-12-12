# homelab-apps

세 홈랩 앱을 독립적으로 빌드하고 검증한다. `main`에 병합하면 CI가 운영 태그 이후 서버 배포에 필요한 변경이 있는 앱의 검증 이미지를 기존 하네스로 릴리스한다. [자동 배포와 롤백](docs/release.md)

| 앱 | 담당 기능 | 운영 도메인 · DB |
| --- | --- | --- |
| [Notion Blog](apps/notion-blog/README.md) | Notion 글을 동기화하고 운영자가 발행한 revision을 공개한다. | [blog.homelab.robinjoon.xyz](https://blog.homelab.robinjoon.xyz) · `notion_blog` |
| [수집 플랫폼](apps/scraping-platform/README.md) | HTTP로 받은 JSON을 어댑터 설정대로 변환해 PostgreSQL에 저장하고 처리 이력을 제공한다. | [scraping-platform.homelab.robinjoon.xyz](https://scraping-platform.homelab.robinjoon.xyz) · `scraping_platform` |
| [Agent Docs](apps/agent-docs/README.md) | 문서·댓글을 웹, REST, MCP와 CLI로 제공한다. | [agent-docs.homelab.robinjoon.xyz](https://agent-docs.homelab.robinjoon.xyz) · `agent_docs` |

## 빌드

JDK 25를 선택하고 저장소 **루트**에서 실행한다.

```sh
./gradlew :apps:notion-blog:build
./gradlew :apps:scraping-platform:build
./gradlew :apps:agent-docs:build
./gradlew :apps:agent-docs:cli:check
./gradlew :samples:architecture:build
./gradlew build
```

앱별 빌드는 검사·테스트·REST Docs를 실행하고 `apps/<id>/build/libs/application.jar`를 만든다. 루트 빌드는 세 앱·CLI·예제·공통 모듈과 `build-logic`을 검증한다. CLI 설치만 하려면 `./gradlew :apps:agent-docs:cli:installDist`를 실행한다. [CI와 이미지 검증](docs/verification.md) · [adocs 사용법](apps/agent-docs/cli/README.md)

## 독립 실행

각 앱의 실행 환경을 준비한 뒤 저장소 루트의 별도 터미널에서 필요한 명령만 실행한다. 아래 포트는 로컬에서 동시에 실행할 때의 예시다.

```sh
SERVER_PORT=8080 ./gradlew :apps:notion-blog:bootRun
PORT=8081 ./gradlew :apps:scraping-platform:bootRun
PORT=8082 AGENT_DOCS_PUBLIC_URL=http://localhost:8082 ./gradlew :apps:agent-docs:bootRun
./gradlew :samples:architecture:bootRun
```

- [블로그](apps/notion-blog/docs/development.md#실행-환경)·[수집 플랫폼](apps/scraping-platform/docs/development.md#실행-환경)·[Agent Docs](apps/agent-docs/docs/development.md#실행-환경)의 자격과 DB를 분리한다. Agent Docs의 OAuth 콜백도 선택한 로컬 주소에 맞춘다.
- JAR는 해당 모듈 디렉터리에서 `java -jar build/libs/application.jar`로 실행한다. 수집 플랫폼과 Agent Docs는 기본 H2 파일 경로가 모두 `./data/application`이므로 같은 디렉터리에서 실행하지 않는다.
- [할 일·주문·재고 예제](samples/architecture/README.md#실행)는 `127.0.0.1:9090`과 전용 메모리 H2를 사용한다. 종료하면 데이터가 사라진다. 운영 이미지와 배포 목록에서 제외한다.

## 작업 시작

- 에이전트는 [공통 지침](AGENTS.md)을 읽고 대상 앱의 지침으로 이동한다. 앱의 소스·Flyway 이력·데이터·배포 단위는 각각 독립적이다.
- 새 앱은 `apps/<id>/build.gradle.kts`에 정의하고 [앱 목록](delivery/apps.json)에 같은 ID를 키로 등록한다. 이미지 경로와 Java 이미지 버전을 정한 뒤 필요한 capability만 선택한다. 루트에서 `./gradlew :apps:<id>:build`로 검증한다. [새 앱과 빌드 구성](docs/verification.md#새-앱)
- 배포 기준 SHA, 수용한 테스트, 이전 계획과 앱별 문서 공간은 [이관 출처](docs/provenance.md)에서 확인한다.
