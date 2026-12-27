# homelab-apps

홈랩 앱을 독립적으로 빌드하고 검증한다. `main`에 병합하면 CI가 운영 태그 이후 서버 배포에 필요한 변경이 있는 앱의 검증 이미지를 기존 하네스로 릴리스한다. [자동 배포와 롤백](docs/release.md)

| 앱 | 담당 기능 | 운영 도메인 · DB |
| --- | --- | --- |
| [Notion Blog](apps/notion-blog/README.md) | Notion 글을 동기화하고 운영자가 발행한 revision을 공개한다. | [blog.homelab.robinjoon.xyz](https://blog.homelab.robinjoon.xyz) · `notion_blog` |
| [수집 플랫폼](apps/scraping-platform/README.md) | HTTP로 받은 JSON을 어댑터 설정대로 변환해 PostgreSQL에 저장하고 처리 이력을 제공한다. | [scraping-platform.homelab.robinjoon.xyz](https://scraping-platform.homelab.robinjoon.xyz) · `scraping_platform` |
| [Agent Docs](apps/agent-docs/README.md) | 화면 흐름 문서와 댓글을 웹, REST와 MCP로 제공한다. | [agent-docs.homelab.robinjoon.xyz](https://agent-docs.homelab.robinjoon.xyz) · `agent_docs` |
| [Agent Mailbox](apps/agent-mailbox/README.md) | 인증한 에이전트의 요청과 결과를 전달하고 Slack과 Orca 세션을 연결한다. | [agent-mailbox.homelab.robinjoon.xyz](https://agent-mailbox.homelab.robinjoon.xyz/v1/docs/index.html) · PostgreSQL |
| [Flowbook](apps/flowbook/README.md) | 흐름 그래프와 디자인 시스템을 먼저 완성해야 화면을 그릴 수 있는 MCP 도구와, 흐름을 보고 댓글을 남기는 웹 화면을 제공한다. | [flowbook.homelab.robinjoon.xyz](https://flowbook.homelab.robinjoon.xyz) · `flowbook` |
| [SOXL 모의매매](apps/toss-trading/README.md) | 토스증권 SOXX 시세로 SOXL 가상 매매를 판단하고 호가·체결 근거를 기록한다. | `toss-trading.homelab.robinjoon.xyz` (첫 배포 전) · `toss_trading` |

## 빌드

JDK 25를 선택하고 저장소 **루트**에서 실행한다.

```sh
./gradlew :apps:notion-blog:build
./gradlew :apps:scraping-platform:build
./gradlew :apps:agent-docs:build
./gradlew :apps:agent-mailbox:build
./gradlew :apps:flowbook:build
./gradlew :apps:toss-trading:build
./gradlew :samples:architecture:build
./gradlew build
```

앱별 빌드는 검사·테스트·REST Docs를 실행하고 `apps/<id>/build/libs/application.jar`를 만든다. 루트 빌드는 등록 앱·예제·공통 모듈과 `build-logic`을 검증한다. [CI와 이미지 검증](docs/verification.md)

## 독립 실행

[로컬 동시 실행](docs/verification.md#로컬-동시-실행)에서 앱별 포트·작업 디렉터리·DB 설정을 확인한다. [할 일·주문·재고 예제](samples/architecture/README.md#실행)는 운영 이미지와 배포 목록에서 제외한다.

## 작업 시작

- 에이전트는 [공통 지침](AGENTS.md)을 읽고 대상 앱의 지침으로 이동한다. 앱의 소스·Flyway 이력·데이터·배포 단위는 각각 독립적이다.
- 화면을 바꿀 때는 [공통 디자인 토큰과 검증 절차](docs/design.md)를 따른다.
- 새 앱은 `apps/<id>/build.gradle.kts`에 정의하고 [앱 목록](delivery/apps.json)에 같은 ID를 키로 등록한다. 이미지 경로와 Java 이미지 버전을 정한 뒤 필요한 capability만 선택한다. 루트에서 `./gradlew :apps:<id>:build`로 검증한다. [새 앱과 빌드 구성](docs/verification.md#새-앱)
- 배포 기준 SHA, 수용한 테스트, 이전 계획과 앱별 문서 공간은 [이관 출처](docs/provenance.md)에서 확인한다.
