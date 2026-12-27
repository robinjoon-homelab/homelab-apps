# 화면 흐름 앱

에이전트가 화면 흐름을 설계하고 화면을 그리는 앱이다. 흐름 그래프와 디자인 시스템을 먼저 완성해야 화면을 저장할 수 있다. 지금은 PostgreSQL 저장과 MCP 도구 네 개(`find`, `read`, `write`, `manage`)가 있다. 로그인, 댓글, 이미지, 웹 화면은 아직 없고 운영에 배포하지 않는다.

- [도메인 결정](docs/domain.md): 규칙과 저장 방식을 그렇게 정한 이유
- [도구 계약](src/docs/asciidoc/index.adoc): 요청과 응답, 오류. 예시는 빌드할 때 테스트에서 만들어 `build/docs/asciidoc/index.html`에 넣는다.
- [작성 문법](src/main/resources/grammar): 에이전트가 `read`의 `grammar` 질문으로 읽는 원본

## 실행

JDK 25와 PostgreSQL이 필요하다. 저장소 루트에서 실행한다. 시작할 때 Flyway로 스키마를 적용하고, 데이터베이스에 연결하지 못하면 시작하지 않는다. 기본 포트는 8080이고 `PORT`로 바꾼다.

```sh
./gradlew :apps:flowbook:build
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/<DB> SPRING_DATASOURCE_USERNAME=<사용자> SPRING_DATASOURCE_PASSWORD=<비밀번호> \
  java -jar apps/flowbook/build/libs/application.jar
```

테스트는 임시 PostgreSQL을 띄우므로 따로 준비할 것이 없다.

`/actuator/health`만 열려 있고 `/mcp`를 비롯한 다른 요청에는 모두 401로 답한다. 로그인이 없어서 아직 아무도 도구를 부를 수 없다. 로그인을 만들 때 [설정](src/main/resources/application.properties)의 사용자 자동 설정 제외를 지우고, 인증한 요청에 [`CallerPrincipal`](src/main/kotlin/xyz/robinjoon/flowbook/application/model/CallerPrincipal.kt)을 싣는다.

## 이름 바꾸기

`flowbook`은 임시 이름이다. 배포하기 전에 바꾼다면 다음 네 곳을 고친다. 클래스, 규칙, 설정에는 이 이름을 쓰지 않는다.

- 앱 디렉터리 `apps/flowbook`과 앱 안내 문서의 명령
- Kotlin 패키지 `xyz.robinjoon.flowbook`
- [앱 목록](../../delivery/apps.json)의 ID와 `imageRepository`
- 루트 [README](../../README.md)와 [AGENTS](../../AGENTS.md)의 링크와 명령
