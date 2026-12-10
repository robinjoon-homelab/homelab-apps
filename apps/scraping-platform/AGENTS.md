# 수집 플랫폼 에이전트 지침

먼저 [루트 에이전트 지침](../../AGENTS.md)을 확인한다. 빌드·검증은 저장소 루트에서 `./gradlew :apps:scraping-platform:build`로 실행한다.

원격만으로 문서 공간을 선택하지 않는다. 실제 공간은 `scrapping-platform`이다. [어댑터 제품 기획](https://agent-docs.homelab.robinjoon.xyz/s/scrapping-platform/d/184aea62-32a4-4a50-9702-68d8f3232e19) · [어댑터 업무 계약](docs/ddd-architecture.md#홈랩-어댑터)

## 작업별 읽기 경로

- **애플리케이션 코드 변경:** [기능 변경](docs/development.md#기능-변경), [패키지 배치](docs/ddd-architecture.md#패키지-배치), [의존 규칙](docs/ddd-architecture.md#의존-규칙), [빈 조립](docs/ddd-architecture.md#의존성-주입과-빈-조립), [코드 작성 규칙](../../docs/code-quality.md).
- **모델·업무 규칙·일관성 변경:** [경계 선정](docs/ddd-architecture.md#새-기능을-분류하는-절차)과 [홈랩 어댑터의 불변 조건](docs/ddd-architecture.md#홈랩-어댑터)과 [기존 예제의 업무 전제](docs/ddd-architecture.md#예제의-업무-규칙)를 확인한다. DB 업무는 [트랜잭션 계약](docs/ddd-architecture.md#트랜잭션)도 적용한다.
- **HTTP 계약 변경:** [API 변경](docs/development.md#api-변경). 정확한 요청·응답은 REST Docs 테스트와 생성 문서에서 확인한다.
- **화면 변경:** [화면 지침](docs/frontend.md).
- **테스트 작성·변경:** [공통 테스트 기준](../../docs/testing.md)과 [앱의 DB 테스트](docs/development.md#테스트-범위)를 따른다. 통합·동시성 테스트는 사람이 대상과 의도를 지시할 때만 작성한다.
- **DB 변경:** [스키마 변경](docs/development.md#스키마-변경). 기존 데이터와 배포된 마이그레이션을 보존한다.
- **검사기·빌드 연결 변경:** [검사기 유지보수](../../docs/quality-maintenance.md).
- **CI·운영 계약:** [루트 검증](../../docs/verification.md)과 [앱별 운영 계약](docs/deployment.md)을 확인한다.
- **로컬 실행:** [실행 환경](docs/development.md#실행-환경)과 [검증 명령](docs/development.md#실행과-검증)을 확인한다.
