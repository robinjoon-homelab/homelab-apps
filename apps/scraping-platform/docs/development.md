# 개발 작업 지침

## 실행 환경

- `JAVA_HOME`을 JDK 25로 설정하고 모든 명령은 모노레포 루트에서 실행한다. 아래 `src/`와 `build/`는 `apps/scraping-platform/` 기준이다. 전역 Gradle을 사용하지 않는다.
- 의존성 변경 전 루트의 `gradle/libs.versions.toml`·`gradle/wrapper/gradle-wrapper.properties`와 앱 `build.gradle.kts`의 버전을 확인한다.
- 로컬 포트는 `PORT`로 설정하며 기본 주소는 `http://localhost:8080`이다. 블로그도 기본 포트를 쓰면 수집 앱을 `PORT=8081 ./gradlew :apps:scraping-platform:bootRun`으로 실행한다. H2 개발 DB를 초기화할 때는 앱을 종료하고 필요한 데이터를 백업한 뒤 앱 작업 디렉터리의 `data/`를 삭제한다.
- 기본 프로필의 DB 연결은 `DB_URL`·`DB_USERNAME`·`DB_PASSWORD` 또는 표준 `SPRING_DATASOURCE_URL`·`SPRING_DATASOURCE_USERNAME`·`SPRING_DATASOURCE_PASSWORD`로 지정한다. H2 외의 DB에는 `DB_DRIVER`도 설정한다.
- 운영 PostgreSQL에는 [배포 계약](deployment.md#컨테이너와-db-계약)의 `prod` 프로필을 사용한다. DB 파일·자격 증명을 커밋하지 않는다.

## 기능 변경

[공통 분류 절차](../../../docs/architecture.md#새-기능을-분류하는-절차)에 따라 [수집 플랫폼 업무 규칙](ddd-architecture.md#홈랩-어댑터)과 [트랜잭션 계약](ddd-architecture.md#트랜잭션)을 확인한다. HTTP·DB를 바꾸면 아래 절차도 수행한다. [선택 근거](../../../docs/architecture.md#변경-설명에-남길-최소-기록)를 남기고 [변경별 검증과 전체 빌드](#실행과-검증)를 실행한다.

## 테스트 범위

[공통 테스트 기준](../../../docs/testing.md)을 적용하고 다음 계약을 확인한다.

- `HomelabIngestServletTest`에서 `POST /ingest/*`의 인증, 202 접수와 `X-Request-Id`, 실패 응답과 [오류 로그](../../../docs/testing.md#실패-응답과-로그)를 확인한다. 202는 대기열 접수다. 저장 완료는 이력의 `STORED`로 확인한다.
- 관리 API의 DB 비밀번호 비노출은 `HomelabAdapterApiDocumentationTest`에서, 이력 스냅샷의 마스킹·크기 제한은 `RequestSnapshotJsonTest`에서 검증한다. 관리자 로그인은 [관리자 홈과 차단 경로](frontend.md#관리자-자격과-닫힘-동작)를 포함해 앱 보안 체인에서 검증한다.
- H2 호환 SQL은 PostgreSQL 호환 모드에서 검증한다. `JdbcAppOutputStore`의 실제 테이블 생성·등록 식별자·변환·저장·거부는 [임시 PostgreSQL 17](../../../docs/testing.md#rdb-출력-어댑터)에서 확인한다. `AppOutputSqlTest`는 SQL 생성 결과만 검증한다.
- `JdbcRequestHistoryStore`는 같은 시각에 들어온 301번째 요청, 최근 300건 보존, 전달 결과가 먼저 도착하거나 삭제 뒤 늦게 갱신되는 경우를 최종 행으로 확인한다.

## API 변경

- `*ApiDocumentationTest`에서 입력 포트를 MockK로 대체하고 MockMvc로 실제 컨트롤러·요청 검증·직렬화·예외 변환의 요청·응답·상태 코드와 필요한 검증 오류·없는 리소스 응답을 검증한다. DB와 서비스 구현을 연결하지 않는다.
- API 변경과 함께 REST Docs 필드 설명을 수정하고 `src/docs/asciidoc/index.adoc`에 생성 스니펫을 연결한다.
- HTTP 상세를 README·개발 가이드에 재작성하지 않는다. 업무 규칙은 [홈랩 어댑터](ddd-architecture.md#홈랩-어댑터)에서 관리한다.
- `build/generated-snippets`와 `build/docs/asciidoc/index.html`을 직접 편집하지 않는다.
- 생성 문서는 전체 빌드가 만든 `build/docs/asciidoc/index.html`과 `application.jar`의 `BOOT-INF/classes/static/docs/index.html`로 확인한다. 화면으로 볼 때는 `ADMIN_USERNAME`, `ADMIN_PASSWORD`를 일회용 값으로 설정하고 `(cd apps/scraping-platform && java -jar build/libs/application.jar)`로 실행해 `http://localhost:8080/docs/index.html`만 열어 로그인하고 `bootRun`을 사용하지 않는다. 자격을 설정하지 않으면 `/docs/**`는 [403](frontend.md#관리자-자격과-닫힘-동작)이다. 이 확인은 HTTP 업무 시나리오 검증이 아니다.

## 스키마 변경

- `src/main/resources/db/migration`의 마지막 버전 다음 번호로 `V<번호>__describe_change.sql`을 추가한다. 배포된 마이그레이션은 수정하지 않는다.
- Flyway로 업무 스키마 DDL을 적용하고 `spring.exposed.generate-ddl=false`를 유지한다. 홈랩에서 관리자가 정의한 출력 테이블은 [전용 출력 스키마](ddd-architecture.md#홈랩-어댑터)에 실행 설정과 같은 트랜잭션으로 만든다.
- 기존 데이터 변환·새 제약의 테스트 작성 여부와 방식은 [테스트 범위](#테스트-범위)를 따른다. 여러 저장 작업에는 [트랜잭션 계약](ddd-architecture.md#트랜잭션)을 적용한다.
- [ScrapingMigrationTest](../src/test/kotlin/com/example/template/config/ScrapingMigrationTest.kt)에서 빈 DB에 V1~V8이 순서대로 적용되고 체크섬이 일치하는지 확인한다. 같은 이력을 재실행할 때 적용 건수는 0건이고 과거 예제와 수집 데이터가 모두 남아야 한다. 주문의 V3에서 V4로의 변환 검증은 [독립 예제](../../../samples/architecture/README.md#검증)에서 수행한다.
- 배포하지 않은 과거 이벤트 초안 V2~V5를 적용한 개인 개발 DB에서 체크섬·스키마 충돌이 나면 필요한 데이터를 백업한 뒤 해당 DB만 다시 만든다. 자동 초기화하지 않는다.

## 실행과 검증

로컬 앱이 필요할 때 실행한다. 앱 실행은 테스트 검증 절차에 포함하지 않는다.

```sh
java -version
./gradlew :apps:scraping-platform:bootRun
```

변경에 해당하는 검증을 먼저 실행한다. 애플리케이션 테스트를 선별할 때는 `:apps:scraping-platform:test` 태스크를 지정한다.

- 도메인·유스케이스: `./gradlew :apps:scraping-platform:test --tests '*HomelabAdapterTest'`처럼 대상 테스트를 지정한다.
- RDB 어댑터: `./gradlew :apps:scraping-platform:test --tests '*ExposedDeliveryStoreTest'`처럼 대상 어댑터 테스트를 지정한다.
- 수집과 예제 분리 시 `./gradlew :apps:scraping-platform:test --tests '*ScrapingMigrationTest' --tests '*ScrapingRoutesTest' --tests '*AdminSecurityFilterChainTest*'`로 DB 이력·핸들러 제거·관리 경로 차단을 함께 확인한다.
- HTTP·문서 검증에는 `./gradlew :apps:scraping-platform:test --tests '*ApiDocumentationTest' --tests '*HomelabIngestServletTest'`를 쓴다.
- 형식: 수정은 `./gradlew :apps:scraping-platform:ktlintFormat`, 확인은 `./gradlew :apps:scraping-platform:ktlintCheck`.
- 검사 규칙: `./gradlew :apps:scraping-platform:detektMain :apps:scraping-platform:detektTest`, `./gradlew :platform:quality-rules:test`. [검사기 지침](../../../docs/quality-maintenance.md)의 회귀 범위도 확인한다.
- 화면: `./gradlew :apps:scraping-platform:uiCheck`. 포맷 수정은 [화면 검증](frontend.md#검증)을 따른다.
- 배포 스크립트: [CI와 로컬 이미지](../../../docs/verification.md#ci와-로컬-이미지)의 Python 테스트도 실행한다.

마지막에 해당 앱의 `./gradlew :apps:scraping-platform:build`와 diff를 확인한다. 공통 변경은 전체 빌드로 검증한다.

```sh
./gradlew build
git diff --check
git diff
```

- 전체 빌드의 규칙 테스트·REST Docs 생성을 생략하지 않는다.
- 검증 후 ktlint 자동 수정도 검토한다. 커밋할 때 자동 수정 파일을 빠뜨리지 않는다.
- 실패 시 `build/reports/tests/test/`, `build/reports/detekt/`, 루트의 `platform/quality-rules/build/reports/tests/test/`를 확인한다. html-validate 실패는 `build/rendered-ui/`의 렌더링 결과를 확인한다.
