# 에이전트 작업 지침

Agent Docs는 사용을 중단했고 서버와 코드는 아직 남아 있다. [agent-docs 공간](https://agent-docs.homelab.robinjoon.xyz/s/agent-docs)(`00e5563c-a475-45fa-94e5-0fed8fb290b2`)의 기획·설계·운영 문서는 과거 자료다. 화면 흐름의 기준은 [루트 지침](../../AGENTS.md#화면-흐름-문서와-구현의-일관성)을 따른다.

먼저 [루트 에이전트 지침](../../AGENTS.md)을 따른다. 실제 사용자 데이터의 [접근 제어 기준](README.md#사용-범위)을 확인한다. 빌드·검증은 저장소 루트에서 `./gradlew :apps:agent-docs:build`로 실행한다.

## 작업별 읽기 경로

- **애플리케이션 코드 변경.** [기능 변경](docs/development.md#기능-변경), [패키지·의존 규칙과 빈 조립](../../docs/architecture.md#패키지-배치), [코드 품질](../../docs/code-quality.md)을 확인한다.
- **모델·업무 규칙·일관성 변경.** [공통 경계 선정](../../docs/architecture.md#새-기능을-분류하는-절차), [Agent Docs 업무 규칙](docs/ddd-architecture.md#업무-규칙)과 [조립](docs/ddd-architecture.md#패키지-배치와-조립), [트랜잭션 계약](docs/ddd-architecture.md#트랜잭션)을 확인한다.
- **HTTP 계약 변경:** [API 변경](docs/development.md#api-변경). 정확한 요청·응답은 REST Docs 테스트와 생성 문서에서 확인한다.
- **테스트 작성·변경.** [공개 동작과 허용 범위](../../docs/testing.md)와 [앱별 검증](docs/development.md#테스트-범위)을 적용한다.
- **DB 변경:** [스키마 변경](docs/development.md#스키마-변경). 기존 데이터와 배포된 마이그레이션을 보존한다.
- **검사기·빌드 연결 변경:** [검사기 유지보수](../../docs/quality-maintenance.md).
- **CI·배포·저장소 등록, 앱 포트·DB 환경변수·배포 이름·도메인 변경:** [배포 계약](docs/deployment.md)과 [워크플로](../../.github/workflows/ci.yml)를 함께 확인한다. 실제 원격 반영과 로컬 검증을 구분한다.
- **실행·검증:** [실행 환경](docs/development.md#실행-환경), [검증 명령](docs/development.md#실행과-검증), [프런트엔드](docs/frontend-architecture.md)를 읽는다.
- **문서만 변경:** 수정할 문서와 연결된 원본의 해당 절을 읽고 링크·조건 보존을 확인한다.
