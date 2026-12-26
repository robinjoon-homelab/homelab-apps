# 네이티브 클라이언트 작업 지침

[저장소 지침](../../../AGENTS.md)과 [Agent Docs 지침](../AGENTS.md)을 따른다. 클라이언트는 이 디렉터리의 Gradle wrapper로 [검증](README.md#검증과-실행)한다. 서버나 웹도 바꿨으면 해당 검증을 별도로 실행한다.

- 화면 흐름 편집 규칙은 `editor-core/src/commonMain`의 순수 Kotlin에서 처리한다. UI, 저장소, 통신, 플랫폼 API에 의존하지 않는다.
- `shared`는 세션 보관과 서버 통신을 맡는다. 화면 흐름 모델을 사용할 수 있다. Compose 의존성을 넣지 않는다.
- `composeApp`은 두 모듈의 공개 계약을 사용한다. 화면에서 직접 HTTP를 호출하거나 WebView를 넣지 않는다.
- `androidApp`과 `desktopApp`은 앱 전용 경로를 전달하고 공통 UI를 시작한다. 서버 구현이나 별도 웹 번들을 포함하지 않는다.
- 변경한 동작의 성공·실패 결과를 `src/commonTest`에서 확인한다. 플랫폼 전용 동작은 해당 기기에서 확인한다. 테스트에 실사용 문서나 인증 정보를 넣지 않는다.
- 의존 경계 변경 시 `checkArchitecture`와 금지 의존 반례를 검증한다. 패키지 변경 시 APK와 DMG를 새로 만들고 서명, 아키텍처, 기동 결과를 따로 보고한다.
