# 블로그 에이전트 지침

먼저 [루트 에이전트 지침](../../AGENTS.md)을 확인한다. 빌드·검증은 저장소 루트에서 `./gradlew :apps:notion-blog:build`로 실행한다.

[앱 설계](docs/ddd-architecture.md)와 [Notion 전환 기획](docs/plans/notion-backed-blog/README.md)을 읽는다. 화면 흐름의 기준은 [루트 지침](../../AGENTS.md#화면-흐름-문서와-구현의-일관성)을 따른다. [모노레포 이전 계획](https://agent-docs.homelab.robinjoon.xyz/s/simple-k3s-herness/d/7cbdf1f7-b36e-4042-a8e1-c1dc7945a56d)은 Agent Docs에 남은 과거 자료다.

## 작업별 읽기 경로

- **애플리케이션 코드 변경.** [기능 변경](docs/development.md#기능-변경), [패키지·의존 규칙과 빈 조립](../../docs/architecture.md#패키지-배치), [코드 품질](../../docs/code-quality.md)을 확인한다.
- **모델·업무 규칙·일관성 변경.** [공통 경계 선정](../../docs/architecture.md#새-기능을-분류하는-절차), [블로그 업무 규칙](docs/ddd-architecture.md#현재-업무-규칙)과 [조립](docs/ddd-architecture.md#패키지-배치와-조립), [트랜잭션 계약](docs/ddd-architecture.md#트랜잭션)을 확인한다.
- **HTTP 계약 변경:** [API 변경](docs/development.md#api-변경). 정확한 요청·응답은 REST Docs 테스트와 생성 문서에서 확인한다.
- **화면 변경:** [화면 지침](docs/frontend.md).
- **테스트 작성·변경.** [공개 동작과 허용 범위](../../docs/testing.md)와 [앱별 검증](docs/development.md#테스트-범위)을 적용한다.
- **DB 변경:** [스키마 변경](docs/development.md#스키마-변경). 기존 데이터와 배포된 마이그레이션을 보존한다.
- **검사기·빌드 연결 변경:** [검사기 유지보수](../../docs/quality-maintenance.md).
- **CI·운영 계약:** [루트 검증](../../docs/verification.md)과 [앱별 운영 계약](docs/deployment.md)을 확인한다.
- **로컬 실행:** [실행 환경](docs/development.md#실행-환경)과 [검증 명령](docs/development.md#실행과-검증)을 확인한다.
