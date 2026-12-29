# 수집 플랫폼

HTTP로 받은 JSON을 활성 어댑터의 스키마·변환·컬럼 매핑에 따라 처리하고, 계산한 행을 대기열에 저장해 앱 DB 또는 외부 PostgreSQL로 전달한다. 관리자는 `/admin/adapters`에서 설정과 최근 요청을 확인한다. [운영 수집 플랫폼](https://scraping-platform.homelab.robinjoon.xyz) · [어댑터 실행과 데이터 계약](docs/homelab.md)

## 작업 시작

- [앱 AGENTS.md](AGENTS.md)에서 변경할 업무의 원본을 찾는다. JDK 25에서 저장소 루트의 `./gradlew :apps:scraping-platform:build`로 검증한다. [실행과 검증](docs/development.md#실행과-검증)
- [홈랩 어댑터](docs/ddd-architecture.md#홈랩-어댑터)가 수신 경로·설정 버전·대기열·저장 자격·요청 이력과 `adapter_output`을 소유한다. 할 일·주문·판매·재고는 [독립 아키텍처 예제](../../samples/architecture/README.md)에서 실행한다.
- 운영 DB는 `scraping_platform`, 컨테이너 포트는 8080이다. 업무 스키마는 이 앱의 [Flyway V1~V8](src/main/resources/db/migration)에서 관리한다. 기본 로컬 DB는 H2 파일이며 PostgreSQL 전용 출력 계약은 [홈랩 가이드](docs/homelab.md)를 따른다.

## 사용 범위

관리자 로그인과 수신용 `HOMELAB_INGEST_TOKEN`은 별개다. 여러 어댑터가 송신 토큰 하나를 공유하므로 동등한 권한의 송신자와 샘플 데이터에 사용한다. 사용자별 인증·인가와 데이터 분리 전에는 실제 사용자 데이터를 취급하지 않는다.

## 작업별 원본

- [개발과 API](docs/development.md) · [관리 화면과 보안](docs/frontend.md) · [기존 배포 계약](docs/deployment.md)
- [공통 코드 품질](../../docs/code-quality.md) · [테스트 기준](../../docs/testing.md) · [검사기 유지보수](../../docs/quality-maintenance.md)
- 과거 자료: [어댑터 제품 기획](https://agent-docs.homelab.robinjoon.xyz/s/scrapping-platform/d/184aea62-32a4-4a50-9702-68d8f3232e19). 사용을 중단한 Agent Docs에 남아 있으며 현재 기준이 아니다.
