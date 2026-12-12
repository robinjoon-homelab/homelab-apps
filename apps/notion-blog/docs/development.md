# 개발 작업 지침

## 실행 환경

- `JAVA_HOME`을 JDK 25로 설정하고 모든 명령은 모노레포 루트에서 실행한다. 아래 `src/`와 `build/`는 `apps/notion-blog/` 기준이다. 전역 Gradle을 사용하지 않는다.
- 의존성 변경 전 루트의 `gradle/libs.versions.toml`·`gradle/wrapper/gradle-wrapper.properties`와 앱 `build.gradle.kts`의 버전을 확인한다. 동적 버전과 snapshot 의존성을 쓰지 않는다.
- 로컬 앱은 PostgreSQL을 사용한다. H2로 대체하지 않는다. `apps/notion-blog/.env.example`을 `apps/notion-blog/local.env`로 복사해 값을 채우고 `set -a; source apps/notion-blog/local.env; set +a`로 불러온다. `local.env`는 커밋하지 않는다.
- 필수 환경변수는 `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `NOTION_TOKEN`, `NOTION_SETTINGS_DATA_SOURCE_ID`다. 선택 값과 기본값은 `src/main/resources/application.yml`의 `notion.*`, `blog.*` 설정을 따른다.
- `NOTION_API_VERSION`은 `2026-03-11`만 허용한다. `BLOG_PUBLIC_BASE_URL`은 하위 경로·사용자 정보·query·fragment 없는 HTTP(S) 원점이며, 빈 값이면 RSS가 503을 반환한다.
- 글 데이터베이스는 `NOTION_POSTS_DATA_SOURCE_ID`와 속성 ID(`NOTION_POSTS_SUMMARY_PROPERTY_ID`, `NOTION_POSTS_TAGS_PROPERTY_ID`)로 지정한다. 모두 선택이며 비우면 카탈로그 스캔이 설정 오류로 실패하고 기존 설정 데이터 소스 동작은 유지된다. 설정 데이터 소스의 `rootPage`도 선택이다.
- 관리 화면은 Spring Security 폼 로그인(`/admin/login`)으로만 열린다. `app.admin.{username,password}`(`ADMIN_USERNAME`, `ADMIN_PASSWORD`) 중 하나라도 비면 로그인 화면을 포함한 `/admin/**`와 `/docs/**` 전체가 `403`으로 닫히고 공개 읽기만 동작한다. 세부 계약은 [화면 지침](frontend.md#관리자-자격과-닫힘-동작)을 따른다. 운영자는 설정한 계정 하나다. 비밀번호는 환경 주입만 쓰고 로그에 출력하지 않으며, 대체 계정을 만들지 않는다.
- 비밀번호는 bcrypt 제한에 맞춰 UTF-8 **72바이트 이하**로 지정하고 Spring 속성 치환 문법(`${…}`)을 넣지 않는다.
- 업로드 파일 한도는 `BLOG_MEDIA_MAX_BYTES`(파일당 기본 25MiB), `BLOG_MEDIA_MAX_IMPORT_BYTES`(글 하나 기본 100MiB), `BLOG_MEDIA_REQUEST_TIMEOUT`(기본 10s), `BLOG_MEDIA_MAX_REDIRECTS`(기본 3)다. 글 카탈로그 스캔 간격은 `BLOG_SYNCHRONIZATION_CATALOG_INTERVAL_MS`(기본 5분)다.
- 로컬 포트는 `SERVER_PORT`로 설정하며 기본 주소는 `http://localhost:8080`이다. 빈 DB에서는 Flyway seed의 설정 동기화 대상부터 처리하며, 사이트 설정과 표현 프로필이 준비되기 전 `/`와 게시글 경로는 503이다.
- 운영 PostgreSQL은 [배포 계약](deployment.md#컨테이너와-db-계약)을 따른다. DB 파일·자격 증명을 커밋하지 않는다.

## 기능 변경

[공통 분류 절차](../../../docs/architecture.md#새-기능을-분류하는-절차)에 따라 [블로그 업무 규칙](ddd-architecture.md#현재-업무-규칙)과 [트랜잭션 계약](ddd-architecture.md#트랜잭션)을 확인한다. HTTP·DB를 바꾸면 아래 절차도 수행한다. [선택 근거](../../../docs/architecture.md#변경-설명에-남길-최소-기록)를 남기고 [변경별 검증과 전체 빌드](#실행과-검증)를 실행한다.

## 테스트 범위

[공통 테스트 기준](../../../docs/testing.md)을 적용하고 다음 계약을 확인한다.

- RDB 어댑터 테스트는 [PostgresAdapterTest](../src/test/kotlin/xyz/robinjoon/notionblog/support/persistence/PostgresAdapterTest.kt)를 상속한다. PostgreSQL 17 프로세스 하나에서 최대 4개 테스트를 병렬로 실행한다. V12에서 V13으로 올릴 때는 `MigratedPostgresDatabase(target = "12")`에 과거 데이터를 넣고 이전 매핑이 보존되는지 확인한다.
- 게시·재게시로 공개본이 어떻게 바뀌는지, `BlockTree`의 루트·자식·표 셀 목록을 바꿔도 이미 만든 revision이 보존되는지 확인한다. 동기화 실패 뒤 다음 대상까지 처리했다고 판단하려면 두 대상의 결과를 각각 확인한다.
- 마이그레이션 등록 실패는 `AdminMigrationRegistrationFailureDocumentationTest`에서 503 응답과 해당 실패의 WARN을 [함께 확인](../../../docs/testing.md#실패-응답과-로그)한다. 관리자 로그인은 [앱별 보안 체인](#api-변경)에서 공개 홈과 닫힘·잠금·실패 리다이렉트를 검증한다. [프록시와 JVM 신뢰 설정](deployment.md#공통-https-프록시)도 확인한다.

## API 변경

- `BlogHttpDocumentationTest`(홈·글·RSS·루트오류)와 `BlogDiscoveryHttpDocumentationTest`(태그·검색·시리즈)에서 입력 포트를 MockK로 대체하고 MockMvc로 실제 컨트롤러·예외 변환·보안 헤더 필터·Thymeleaf·RSS 렌더링의 요청·응답·상태 코드와 404·503·조건부 요청 응답을 검증한다. 관리 화면·관리 명령·공개/관리 파일 경로는 `AdminHttpDocumentationTest`(로그인·글관리·미리보기·발행확인·명령·미디어)와 `AdminManagementHttpDocumentationTest`(홈설정·태그·분류·시리즈관리)에서 입력 포트를 MockK로 대체하고 MockMvc로 실제 컨트롤러·예외 변환·보안 헤더 필터·Thymeleaf 렌더링을 검증한다. `AdminMigrationHttpDocumentationTest`는 DB 링크 조회·필드 매핑·글별 이전·실패 결과와 권한 안내를 같은 방식으로 검증한다. 다섯 테스트 모두 DB와 서비스 구현을 연결하지 않는다.
- 관리 경로의 인증·권한·CSRF·로그아웃은 보안 설정과 탐침 컨트롤러만 연결한 `AdminSecurityFilterChainTest`·`AdminSecurityClosedChainTest`에서 검증한다.
- API 변경과 함께 REST Docs 설명을 수정하고 `src/docs/asciidoc/index.adoc`에 생성 스니펫을 연결한다. 문서는 같은 출처 스타일만 쓰므로 외부 글꼴·스크립트를 불러오는 Asciidoctor 속성을 켜지 않는다.
- HTTP 상세를 README·개발 가이드에 재작성하지 않는다. 업무 규칙은 [아키텍처 문서](ddd-architecture.md#현재-업무-규칙)에서 관리한다.
- `build/generated-snippets`와 `build/docs/asciidoc/index.html`을 직접 편집하지 않는다.
- 생성 문서는 전체 빌드가 만든 `build/docs/asciidoc/index.html`과 `application.jar`의 `BOOT-INF/classes/static/docs/index.html`로 확인한다. 화면으로 볼 때는 `ADMIN_USERNAME`, `ADMIN_PASSWORD`를 일회용 값으로 설정하고 `(cd apps/notion-blog && java -jar build/libs/application.jar)`로 실행해 `http://localhost:8080/docs/index.html`만 열어 로그인하고 `bootRun`을 사용하지 않는다. 자격을 설정하지 않으면 `/docs/**`는 [403](frontend.md#관리자-자격과-닫힘-동작)이다. 이 확인은 HTTP 업무 시나리오 검증이 아니다.

## 스키마 변경

- `src/main/resources/db/migration`의 마지막 버전 다음 번호로 `V<번호>__describe_change.sql`을 추가한다. 배포된 마이그레이션은 수정하지 않는다. 기존 테이블·행·UUID·이력을 삭제하거나 덮어쓰지 않는 추가형으로 쓰고, 기존 데이터 이전은 앱의 멱등 시작 작업([레거시 글 이전](ddd-architecture.md#레거시-글-이전))에서 한다.
- Flyway로만 DDL을 적용하고 `spring.exposed.generate-ddl=false`를 유지한다.
- 기존 데이터 변환·새 제약의 테스트 작성 여부와 방식은 [테스트 범위](#테스트-범위)를 따른다. 여러 저장 작업에는 [트랜잭션 계약](ddd-architecture.md#트랜잭션)을 적용한다.
- 스냅샷 JSON 형식을 바꾸면 `schemaVersion`을 관리하고 `src/test/resources/snapshot/schema-v1`의 기존 스냅샷을 계속 읽는지 검증한다.

## 실행과 검증

로컬 앱이 필요할 때 실행한다. 앱 실행은 테스트 검증 절차에 포함하지 않는다.

```sh
java -version
set -a; source apps/notion-blog/local.env; set +a
./gradlew :apps:notion-blog:bootRun
```

변경에 해당하는 검증을 먼저 실행한다. 애플리케이션 테스트를 선별할 때는 `:apps:notion-blog:test` 태스크를 지정한다.

- 도메인·유스케이스: `./gradlew :apps:notion-blog:test --tests '*SynchronizePostServiceTest'`처럼 대상 테스트를 지정한다.
- RDB 어댑터: `./gradlew :apps:notion-blog:test --tests '*ExposedPostRepositoryTest'`처럼 대상 어댑터 테스트를 지정한다.
- HTTP·문서: `./gradlew :apps:notion-blog:test --tests '*HttpDocumentationTest'`(공개 `BlogHttpDocumentationTest`, 관리 `AdminHttpDocumentationTest`).
- 형식: 수정은 `./gradlew :apps:notion-blog:ktlintFormat`, 확인은 `./gradlew :apps:notion-blog:ktlintCheck`.
- 검사 규칙: `./gradlew :apps:notion-blog:detektMain :apps:notion-blog:detektTest`, `./gradlew :platform:quality-rules:test`. [검사기 지침](../../../docs/quality-maintenance.md)의 회귀 범위도 확인한다.
- 화면: `./gradlew :apps:notion-blog:uiCheck`. 포맷 수정은 [화면 검증](frontend.md#검증)을 따른다.
- 배포 스크립트: [CI와 로컬 이미지](../../../docs/verification.md#ci와-로컬-이미지)의 Python 테스트도 실행한다.

마지막에 해당 앱의 `./gradlew :apps:notion-blog:build`와 diff를 확인한다. 공통 변경은 전체 빌드로 검증한다.

```sh
./gradlew build
git diff --check
git diff
```

- 전체 빌드의 규칙 테스트·REST Docs 생성을 생략하지 않는다.
- 검증 후 ktlint 자동 수정도 검토한다. 커밋할 때 자동 수정 파일을 빠뜨리지 않는다.
- 실패 시 `build/reports/tests/test/`, `build/reports/detekt/`, 루트의 `platform/quality-rules/build/reports/tests/test/`를 확인한다. html-validate 실패는 `build/rendered-ui/`의 렌더링 결과를 확인한다.
