# Flowbook 에이전트 지침

먼저 [루트 에이전트 지침](../../AGENTS.md)을 확인한다. 빌드·검증은 저장소 루트에서 `./gradlew :apps:flowbook:build`로 실행한다.

## 작업별 읽기 경로

- **업무 규칙 변경:** [도메인 결정](docs/domain.md)에서 이유를 먼저 확인한다. 규칙을 바꾸면 통과와 거절 테스트를 함께 고친다. 저장된 흐름은 새 규칙을 어겨도 읽히고 [위반 목록](docs/domain.md#판정)에 나온다.
- **로그인과 에이전트 연결 변경:** [접근 규칙](docs/domain.md#접근)을 먼저 확인한다. Claude Code와 Codex가 이 방식으로 연결하므로 메타데이터, 오류 코드, 돌아갈 주소 비교를 바꾸면 두 클라이언트로 직접 연결해 본다. 토큰과 코드 원문을 저장하거나 로그에 남기지 않는다.
- **애플리케이션 코드 변경:** [패키지·의존 규칙과 빈 조립](../../docs/architecture.md#패키지-배치)과 [코드 품질](../../docs/code-quality.md)을 확인한다.
- **웹 화면 변경:** [구조와 시안 그리기](docs/frontend.md)를 확인하고 `pnpm check`를 통과시킨다. 화면은 `pnpm dev:fake`로 밝은 모드와 어두운 모드, 넓은 폭과 좁은 폭에서 직접 본다.
- **테스트 작성·변경:** [테스트 범위](../../docs/testing.md)를 따른다. 규칙을 모두 지킨 예시가 필요하면 [메모 앱 흐름](src/test/kotlin/xyz/robinjoon/flowbook/design/example/NotesFlow.kt)과 [디자인 시스템](src/test/kotlin/xyz/robinjoon/flowbook/design/example/NotesKit.kt)을 쓴다.
- **도구 변경:** [도구 계약](src/docs/asciidoc/index.adoc)과 [작성 문법](src/main/resources/grammar)을 함께 고친다. 규칙이나 적을 수 있는 값을 더하고 문법에 빠뜨리면 테스트가 실패한다. 도구 정의와 응답의 크기, 데이터베이스 문장 수도 테스트로 고정돼 있다.
- **부품 모양의 허용 목록 변경:** [뜻](look/README.md)을 먼저 확인한다. `look/allowed.json`을 고치고 `look/cases.json`에 통과와 거절 사례를 더한다. 서버와 웹이 같은 파일을 읽으므로 양쪽 테스트를 모두 돌린다. [모양을 좁게 받는 이유](docs/domain.md#부품-모양)
- **저장 형식 변경:** 저장된 본문을 읽을 수 있게 형식 번호를 올리고 옛 형식을 읽는 코드를 남긴다. 배포한 마이그레이션은 고치지 않는다. 이 앱은 PostgreSQL만 쓴다.
- **앱 이름 변경:** [고칠 곳](README.md#이름-바꾸기)을 확인한다.
- **CI와 앱 등록:** [빌드와 이미지 검증](../../docs/verification.md)을 확인한다. `main`에 병합하면 자동으로 배포한다. [배포와 롤백](../../docs/release.md)
