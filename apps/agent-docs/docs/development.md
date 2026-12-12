# 개발 작업 지침

## 실행 환경

- `JAVA_HOME`을 JDK 25로 설정하고 모노레포 루트에서 `./gradlew`를 실행한다.
- 의존성 변경 전 [버전 카탈로그](../../../gradle/libs.versions.toml)와 [Gradle Wrapper](../../../gradle/wrapper/gradle-wrapper.properties)의 버전을 확인한다.
- 로컬 API는 `http://localhost:8080`으로 호출한다. H2 개발 DB를 초기화할 때는 앱을 종료하고 필요한 데이터를 백업한 뒤 `data/`를 삭제한다.
- 기본 프로필의 DB 연결은 `DB_URL`·`DB_USERNAME`·`DB_PASSWORD` 또는 표준 `SPRING_DATASOURCE_URL`·`SPRING_DATASOURCE_USERNAME`·`SPRING_DATASOURCE_PASSWORD`로 지정한다. H2 외의 DB에는 `DB_DRIVER`도 설정한다.
- 운영 PostgreSQL에는 [배포 계약](deployment.md#컨테이너와-db-계약)의 `prod` 프로필을 사용한다. DB 파일·자격 증명을 커밋하지 않는다.
- `AGENT_DOCS_OWNER`에 소유자 GitHub 로그인을 지정한다. 비어 있으면 앱이 시작하지 않는다. 초대 없이 로그인만 허용할 로그인은 `AGENT_DOCS_MEMBERS`에 쉼표로 적는다. 이 목록은 스페이스 권한을 주지 않고, 소유자가 스페이스에 초대한 로그인은 이 목록에 없어도 로그인한다.
- GitHub 로그인에는 GitHub OAuth App의 `GITHUB_CLIENT_ID`·`GITHUB_CLIENT_SECRET`이 필요하다. 콜백 주소는 `<공개 주소>/login/oauth2/code/github`다.
- `AGENT_DOCS_PUBLIC_URL`에 브라우저와 MCP 클라이언트가 쓰는 주소를 지정한다. 기본값은 `http://localhost:8080`이며 OAuth 메타데이터·토큰 대상이 이 주소를 따른다.
- 첨부 파일은 기본으로 `AGENT_DOCS_ASSET_DIR`(기본 `./data/assets`)에 저장한다. S3 호환 저장소는 `AGENT_DOCS_ASSET_STORE=s3`와 `AGENT_DOCS_S3_BUCKET`·`AGENT_DOCS_S3_ENDPOINT`·`AGENT_DOCS_S3_REGION`·`AGENT_DOCS_S3_PREFIX`(기본 없음)로 지정하고, 접근 키는 `AGENT_DOCS_S3_ACCESS_KEY`·`AGENT_DOCS_S3_SECRET_KEY`로 넘긴다. 버킷과 접근 키가 없으면 시작하지 않는다.
- 웹 화면은 `frontend/`에서 [프런트엔드 명령](frontend-architecture.md#명령)으로 실행한다. 개발 서버는 API를 `http://localhost:8080`으로 프록시한다.

## 기능 변경

[공통 분류 절차](../../../docs/architecture.md#새-기능을-분류하는-절차)에 따라 [Agent Docs 업무 규칙](ddd-architecture.md#업무-규칙)과 [트랜잭션 계약](ddd-architecture.md#트랜잭션)을 확인한다. HTTP·DB를 바꾸면 아래 절차도 수행한다. [선택 근거](../../../docs/architecture.md#변경-설명에-남길-최소-기록)를 남기고 [변경별 검증과 전체 빌드](#실행과-검증)를 실행한다.

## 테스트 범위

[공통 테스트 기준](../../../docs/testing.md)을 적용하고 다음 계약을 확인한다.

- H2 테스트는 PostgreSQL 호환 모드를 기본으로 쓴다. `ExposedLifecycleAssignmentStoreTest`와 `ExposedTemplateRepositoryTest`는 H2 기본 모드를 유지한다. 문서·리비전, 라이프사이클 배정·삭제는 [검증 대상 어댑터](../../../docs/testing.md#rdb-출력-어댑터)가 남긴 행과 제약으로 확인한다.
- `FolderBackfill`의 경로 충돌·재시도와 `SignInFailureHandler`의 인증 실패는 [실패 응답과 로그](../../../docs/testing.md#실패-응답과-로그)를 따른다. 해당 실패의 WARN을 확인하고 문서 경로와 인증 정보의 원문이 노출되지 않게 한다.
- [React](frontend-architecture.md#테스트-범위)에서 편집 권한과 저장 후 상태를 검증한다. [CLI](../cli/README.md)는 독립 설치본의 `adocs help`, 충돌 복구와 로컬 편집 보존, 인증 정보 비노출을 확인한다.

## API 변경

- `*ApiDocumentationTest`에서 입력 포트를 MockK로 대체하고 MockMvc로 실제 컨트롤러·요청 검증·직렬화·예외 변환의 요청·응답·상태 코드와 필요한 검증 오류·없는 리소스 응답을 검증한다. DB와 서비스 구현을 연결하지 않는다.
- API 변경과 함께 REST Docs 필드 설명을 수정하고 `src/docs/asciidoc/index.adoc`에 생성 스니펫을 연결한다.
- HTTP 상세를 README·개발 가이드에 재작성하지 않는다. 업무 규칙은 [아키텍처 문서](ddd-architecture.md#업무-규칙)에서 관리한다.
- `build/generated-snippets`와 `build/docs/asciidoc/index.html`을 직접 편집하지 않는다.
- 생성 문서는 전체 빌드가 만든 `build/docs/asciidoc/index.html`과 `application.jar`의 `BOOT-INF/classes/static/docs/index.html`로 확인한다. 화면에서 확인하려면 `(cd apps/agent-docs && java -jar build/libs/application.jar)`로 실행하고 `http://localhost:8080/docs/index.html`을 연다. 이 확인은 HTTP 업무 시나리오 검증이 아니다.

## 스키마 변경

- `src/main/resources/db/migration`의 마지막 버전 다음 번호로 `V<번호>__describe_change.sql`을 추가한다. 배포된 마이그레이션은 수정하지 않는다.
- Flyway로만 DDL을 적용하고 `spring.exposed.generate-ddl=false`를 유지한다.
- 기존 데이터 변환·새 제약의 테스트 작성 여부와 방식은 [테스트 범위](#테스트-범위)를 따른다. 여러 저장 작업에는 [트랜잭션 계약](ddd-architecture.md#트랜잭션)을 적용한다.

## 실행과 검증

로컬 앱이 필요할 때 실행한다. 앱 실행은 테스트 검증 절차에 포함하지 않는다.

```sh
java -version
./gradlew :apps:agent-docs:bootRun
```

변경에 해당하는 검증을 먼저 실행한다. 애플리케이션 테스트를 선별할 때는 `:apps:agent-docs:test` 태스크를 지정한다.

- 도메인·유스케이스: `./gradlew :apps:agent-docs:test --tests '*DocumentServiceTest'`처럼 대상 테스트를 지정한다.
- RDB 어댑터: `./gradlew :apps:agent-docs:test --tests '*ExposedDocumentRepositoryTest'`처럼 대상 어댑터 테스트를 지정한다.
- HTTP·문서: `./gradlew :apps:agent-docs:test --tests '*ApiDocumentationTest'`.
- 형식: 수정은 `./gradlew :apps:agent-docs:ktlintFormat`, 확인은 `./gradlew :apps:agent-docs:ktlintCheck`.
- 검사 규칙: `./gradlew :apps:agent-docs:detekt`, `./gradlew :platform:quality-rules:test`. [검사기 지침](../../../docs/quality-maintenance.md)의 회귀 범위도 확인한다.
- 배포 스크립트: [CI와 로컬 이미지](../../../docs/verification.md#ci와-로컬-이미지)의 Python 테스트도 실행한다.
- 웹 화면: `./gradlew :apps:agent-docs:frontendCheck`. 전체 빌드도 이 검사를 포함한다.
- CLI: `./gradlew :apps:agent-docs:cli:check`로 테스트와 설치본 `help`를 실행한다.

마지막에 전체 빌드와 diff를 확인한다.

```sh
./gradlew :apps:agent-docs:build
git diff --check
git diff
```

- 전체 빌드의 규칙 테스트·REST Docs 생성을 생략하지 않는다.
- 검증 후 ktlint 자동 수정도 검토한다. 커밋할 때 자동 수정 파일을 빠뜨리지 않는다.
- 실패 시 각 프로젝트의 `build/reports/tests/test/`·`build/reports/detekt/`를 확인한다.
