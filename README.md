# homelab-apps

두 홈랩 앱을 독립적으로 빌드하고 검증한다. 운영 배포는 앱별로 전환하며 초기 상태는 모두 `off`다. 전환한 앱은 `main`의 변경 경로에 따라 검증한 이미지를 기존 하네스로 릴리스한다. [운영 전환과 롤백](docs/release.md)

| 앱 | 담당 기능 | 운영 도메인 · DB |
| --- | --- | --- |
| [Notion Blog](apps/notion-blog/README.md) | Notion 글을 동기화하고 운영자가 발행한 revision을 공개한다. | [blog.homelab.robinjoon.xyz](https://blog.homelab.robinjoon.xyz) · `notion_blog` |
| [수집 플랫폼](apps/scraping-platform/README.md) | HTTP로 받은 JSON을 어댑터 설정대로 변환해 PostgreSQL에 저장하고 처리 이력을 제공한다. | [scraping-platform.homelab.robinjoon.xyz](https://scraping-platform.homelab.robinjoon.xyz) · `scraping_platform` |

## 빌드

JDK 25를 선택하고 저장소 **루트**에서 실행한다.

```sh
./gradlew :apps:notion-blog:build
./gradlew :apps:scraping-platform:build
./gradlew build
```

앞의 두 명령은 해당 앱의 검사·테스트·REST Docs를 실행하고 `apps/<id>/build/libs/application.jar`를 만든다. 마지막 명령은 두 앱과 공통 모듈 전체를 검증한다. [CI와 이미지 검증](docs/verification.md)

## 작업 시작

- 에이전트는 [공통 지침](AGENTS.md)을 읽고 대상 앱의 지침으로 이동한다. 두 앱의 소스·Flyway 이력·데이터·배포 단위는 각각 독립적이다.
- 새 앱은 `apps/<id>/build.gradle.kts`에 정의하고 [앱 목록](delivery/apps.json)에 같은 ID를 키로 등록한다. 이미지 경로와 Java 이미지 버전을 정한 뒤 필요한 capability만 선택한다. 루트에서 `./gradlew :apps:<id>:build`로 검증한다. [새 앱과 빌드 구성](docs/verification.md#새-앱)
- 배포 기준 SHA, 수용한 테스트, 이전 계획과 앱별 문서 공간은 [이관 출처](docs/provenance.md)에서 확인한다.
