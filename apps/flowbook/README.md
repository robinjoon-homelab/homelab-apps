# 화면 흐름 앱

에이전트가 화면 흐름을 설계하고 화면을 그리는 앱이다. 흐름 그래프와 디자인 시스템을 먼저 완성해야 화면을 저장할 수 있다. 지금은 앱 뼈대, [도메인 규칙](docs/domain.md), [웹 화면](docs/frontend.md)이 있다. 저장, HTTP, MCP, 로그인은 아직 없어 웹은 예제 데이터로만 볼 수 있고 운영에 배포하지 않는다.

## 실행

JDK 25로 저장소 루트에서 실행한다. 데이터베이스가 없어도 시작된다. 기본 포트는 8080이고 `PORT`로 바꾼다.

```sh
./gradlew :apps:flowbook:build
java -jar apps/flowbook/build/libs/application.jar
```

서버 없이 웹 화면만 보려면 `apps/flowbook/frontend`에서 `pnpm install`과 `pnpm dev:fake`를 실행한다.

`/actuator/health`만 열려 있고 다른 요청에는 모두 401로 답한다. [설정](src/main/resources/application.properties)에서 데이터베이스와 사용자 자동 설정을 꺼 두었다. 저장과 로그인을 만들 때 해당 줄을 지운다.

## 이름 바꾸기

`flowbook`은 임시 이름이다. 배포하기 전에 바꾼다면 다음 네 곳을 고친다. 클래스, 규칙, 설정에는 이 이름을 쓰지 않는다.

- 앱 디렉터리 `apps/flowbook`과 앱 안내 문서의 명령
- Kotlin 패키지 `xyz.robinjoon.flowbook`
- [앱 목록](../../delivery/apps.json)의 ID와 `imageRepository`
- 루트 [README](../../README.md)와 [AGENTS](../../AGENTS.md)의 링크와 명령
