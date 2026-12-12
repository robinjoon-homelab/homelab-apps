# 테스트 범위

앱의 단위 테스트 대상과 검증 수준을 정한다.

- 테스트 대상 함수가 본문에서 서로 다른 함수를 2개 이상 호출할 때만 그 함수의 테스트를 작성한다. 다른 함수 하나에 처리를 넘기는 단순 위임은 작성 대상에서 제외한다.
- 호출 수는 테스트 코드가 아니라 대상 함수 본문에서 센다. 같은 함수의 반복 호출은 하나로 보고, 테스트 준비·단언에서 부르는 함수는 세지 않는다.
- 생성자·`init` 블록에도 같은 기준을 적용한다. 내장·표준·라이브러리 함수와 생성자 호출도 호출로 센다.
- 트랜잭션 동작은 프레임워크를 신뢰하고 테스트 작성 대상에서 제외한다.

작성 대상은 다음 방식으로 검증한다.

- 사람이 특정 대상의 내부 호출 검증을 명확히 지시한 경우에만 그 검증을 허용한다. 그 외의 테스트는 반환값·예외·공개 상태 변화·저장 결과·HTTP 요청/응답 계약처럼 외부에서 관찰 가능한 결과를 검증한다.
- 내부의 특정 함수·의존성을 호출했는지, 호출하지 않았는지, 몇 번·어떤 순서·인자로 호출했는지는 검증하지 않는다. MockK의 `verify`·`verifySequence`·`confirmVerified`뿐 아니라 spy·호출 기록·카운터·인자 캡처로 같은 검증을 우회하지 않는다. MockK는 의존성의 입력과 응답을 준비하는 데 사용한다.
- 기존 테스트에 결과 단언이 있으면 호출 검증만 제거한다. 호출 검증만 있는 테스트는 같은 단위의 결과 검증으로 바꾸고, 변경이 어려우면 삭제한다. 테스트를 유지하려고 운영 계약을 바꾸거나 통합 테스트·가짜 저장소를 추가하지 않는다.
- 외부 API의 메서드·경로·헤더·본문은 로컬 HTTP 대역이 받은 요청에서 확인한다. 요청 횟수만으로 성공이나 실패를 판정하지 않는다.

| 대상 | 방식 |
| --- | --- |
| 도메인 모델·값 | 프레임워크와 모킹 없이 순수 단위 테스트로 검증한다. |
| 순수 Kotlin 객체가 아닌 의존이 필요한 단위(유스케이스 등) | 출력 포트와 외부 효과를 MockK로 대체한다. 도메인 객체·값·`Clock.fixed`는 실제 값을 쓴다. |
| RDB 출력 어댑터 | 어댑터 하나를 운영 Flyway로 만든 DB에 연결해 저장·조회·매핑·제약·예외 변환을 검증한다. H2 호환 SQL은 수집 플랫폼·Agent Docs의 H2 Flyway fixture를 사용하고 PostgreSQL 전용 DDL은 공통 `MigratedPostgresDatabase`를 쓴다. |
| HTTP 입력 어댑터·외부 API 어댑터 | 입력 포트·외부 의존을 MockK로 대체하고 MockMvc·REST Docs·MockWebServer 등으로 어댑터 하나의 계약을 검증한다. 실제 Notion API를 호출하지 않는다. |

- PostgreSQL fixture는 일반 사용자로 테스트 JVM에 로컬 PostgreSQL 17을 띄운다. Docker와 운영 DB 자격 없이 사용할 수 있다. 각 테스트는 운영 마이그레이션과 초기 데이터를 적용한 독립 DB를 만들고 `use` 또는 `@AfterEach`에서 닫는다. `SchemaUtils.create`나 테스트용 DDL 복제로 대체하지 않는다. [PostgreSQL fixture](../platform/postgres-test-support/src/main/kotlin/homelab/testing/postgres/MigratedPostgresDatabase.kt) · [H2 fixture](../apps/scraping-platform/src/test/kotlin/com/example/template/support/persistence/MigratedH2Database.kt)
- 기본 생성자는 최신 스키마를 만든다. 이전 버전 검증은 `target`으로 시작해 `execute`로 과거 데이터를 넣고 `migrate()`한 뒤 `inTransaction`에서 어댑터로 결과를 확인한다. [블로그 테스트 설정](../apps/notion-blog/docs/development.md#테스트-범위)
- 비밀을 받는 HTTP 경계에는 고유한 테스트용 비밀을 보내 상태·응답 본문·헤더를 확인한다. 실패 로그는 실제 요청의 업무 식별 정보와 실패 유형이 기대 레벨에 기록됐는지 확인한 뒤 캡처 전체에서 원문이 빠졌는지 단언한다. 로그가 있는 경계는 비밀을 입력이나 예외에 포함해 검사한다. 마스킹 문구나 접두사를 고정하지 않는다.
- 그 밖의 통합 시나리오·동시성 테스트는 사람이 대상과 의도를 명시했을 때만 작성한다. 블로그의 프록시·JVM 신뢰 설정은 [운영 계약](../apps/notion-blog/docs/deployment.md#공통-https-프록시)도 확인한다.
- 공통 ArchUnit·DDD·BC 규칙, detekt 규칙과 fixture 테스트는 기본 빌드에 유지한다. 앱별 소스 정규식, HTTP 경로 전체 허용 목록, CI 파일의 작성 문구·단계 순서를 검사하는 테스트는 추가하지 않는다. 범위 밖 테스트를 `@Disabled`·태그 제외로 남기지 않는다.
