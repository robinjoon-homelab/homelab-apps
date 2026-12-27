# 화면 흐름 앱 에이전트 지침

먼저 [루트 에이전트 지침](../../AGENTS.md)을 확인한다. 빌드·검증은 저장소 루트에서 `./gradlew :apps:flowbook:build`로 실행한다.

## 작업별 읽기 경로

- **업무 규칙 변경:** [도메인 결정](docs/domain.md)에서 이유를 먼저 확인한다. 규칙을 바꾸면 통과와 거절 테스트를 함께 고친다. 저장된 흐름은 새 규칙을 어겨도 읽히고 [위반 목록](docs/domain.md#판정)에 나온다.
- **애플리케이션 코드 변경:** [패키지·의존 규칙과 빈 조립](../../docs/architecture.md#패키지-배치)과 [코드 품질](../../docs/code-quality.md)을 확인한다.
- **웹 화면 변경:** [구조와 시안 그리기](docs/frontend.md)를 확인하고 `pnpm check`를 통과시킨다. 화면은 `pnpm dev:fake`로 밝은 모드와 어두운 모드, 넓은 폭과 좁은 폭에서 직접 본다.
- **부품에 쓸 수 있는 태그와 스타일 변경:** [허용 목록](look/README.md)만 고친다. 서버와 웹이 같은 파일을 읽는다.
- **테스트 작성·변경:** [테스트 범위](../../docs/testing.md)를 따른다. 규칙을 모두 지킨 예시가 필요하면 [메모 앱 흐름](src/test/kotlin/xyz/robinjoon/flowbook/design/example/NotesFlow.kt)과 [디자인 시스템](src/test/kotlin/xyz/robinjoon/flowbook/design/example/NotesKit.kt)을 쓴다.
- **앱 이름 변경:** [고칠 곳](README.md#이름-바꾸기)을 확인한다.
- **CI와 앱 등록:** [빌드와 이미지 검증](../../docs/verification.md)을 확인한다. `deploy/release-mode`가 없어 병합해도 배포하지 않는다.
