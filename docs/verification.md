# 빌드와 이미지 검증

모든 명령은 JDK 25를 선택한 뒤 저장소 루트에서 실행한다. 앱별 Gradle 태스크는 [빌드 진입점](../README.md#빌드)을 사용한다. 앱의 테스트 결과·스니펫·REST Docs는 각 앱의 `apps/<id>/build/` 아래 `test-results/`, `generated-snippets/`, `docs/asciidoc/`에서 확인한다.

## CI와 로컬 이미지

PR 소스 검증은 병합 기준점과 소스 커밋 사이의 변경 경로를 소스 SHA의 앱 등록부에 적용한다. GitHub 병합 커밋의 파일 트리가 소스와 다르면 PR 이벤트의 대상 브랜치 SHA와 병합 SHA를 비교한다. 이때는 병합 커밋의 경로와 등록부로 앱을 골라 병합 SHA에서 검증한다. 추가 체크 이름에는 `(merge)`가 붙는다. 같은 PR의 새 실행은 이전 실행을 취소한다. [워크플로](../.github/workflows/ci.yml)

`main` push는 이전·새 커밋 사이의 검증 대상에 하네스에 아직 반영되지 않은 배포 대상 앱을 더한다. 기본 수동 실행(`operation=verify`)은 등록된 모든 앱을 검증한다. PR과 기본 push 검증에서 루트·앱의 README·AGENTS·CLAUDE와 `docs/` 아래 Markdown은 문서 링크와 CI 도구 검사를 받는다. 자동 배포 중인 앱에는 안내 문서 변경도 배포 경로 규칙을 적용한다. [운영 대상 선정](release.md#대상-선정)

`kotlin-cli` 앱의 `apps/<id>/cli/` 변경은 CLI `check`로 테스트와 설치본 실행을 검증한다. 서버·React 경로나 공통 빌드 설정도 바뀌면 그 앱의 전체 빌드를 실행하고 이미지를 검증한다. 배포 기준 SHA 이후 서버 변경이 남아 있으면 push 경로가 CLI만 포함하더라도 전체 빌드로 전환한다.

선택·검증 job은 `contents: read` 권한을 쓴다. 로컬 이미지에는 빌드한 커밋 SHA, 앱 ID, 실행 ID와 시도를 기록한다. Docker 빌드는 앱별 `main-<id>` 캐시를 읽고 `main`의 push·수동 실행에서만 갱신한다. 보고서 이름에는 앱, 검증 모드(`source` 또는 `merge`), 커밋 SHA가 들어간다. 검증 보고서와 API 문서는 7일 보관한다.

```sh
python3 delivery/ci.py check-docs
python3 -m unittest discover -s delivery/tests -v
python3 -m unittest discover -s platform/thymeleaf-kit/scripts/tests -v
python3 delivery/ci.py select --event workflow_dispatch
```

로컬 이미지 검증에는 Docker가 필요하다. `APP`에 검증할 ID를 설정한다. `image-context`가 해당 앱의 JAR, Dockerfile, 신뢰 검사 소스와 .dockerignore만 준비하고 사용할 Java 이미지 버전을 출력한다.

```sh
APP=agent-docs  # notion-blog, scraping-platform도 가능
./gradlew ":apps:${APP}:build"
git diff --exit-code
temp_dir=$(mktemp -d)
image_version=$(python3 delivery/ci.py image-context "$APP" "$temp_dir/context")
docker buildx build --platform linux/amd64 --pull --load \
  --build-arg "JAVA_IMAGE_VERSION=$image_version" -t "$APP:local" "$temp_dir/context"
bash delivery/verify-runtime-image.sh "$APP:local" "apps/$APP/build/libs/application.jar"
```

검사기는 이미지 안의 JAR와 빌드한 JAR의 SHA-256, 플랫폼, UID/GID, 런타임 신뢰 저장소를 확인한다. 블로그·Agent Docs의 Java 이미지 버전은 `25.0.5.1_2`, 수집 플랫폼은 `25`다. 앱별 최초 생성 설정은 `apps/<id>/deploy/bootstrap.json`에 있다. 운영 릴리스는 기존 워크로드의 이미지 태그만 바꾼다. [런타임 신뢰 검증](../delivery/security/README.md)

## 새 앱

[앱 목록](../delivery/apps.json)의 ID는 소문자 영숫자와 단어 사이 하이픈으로 쓴다. `imageRepository`, `javaImageVersion`, `capabilities`를 등록하면 [Gradle settings](../settings.gradle.kts)가 `:apps:<id>`를 포함한다. 앱은 자기 소스·테스트·Flyway·설정·산출물을 소유한다. 앱 간 Gradle 의존을 만들지 않는다.

`apps/<id>/deploy/release-mode`를 생략하면 새 앱은 검증 전용(`off`)이다. 운영 전환 전에 하네스에 같은 이름·이미지 경로의 워크로드가 있어야 한다.

- `architecture-tests`는 공통 ArchUnit·DDD·BC 검사기를 연결한다. 앱이 자기 루트 패키지·시작 클래스·BC·어그리게이트를 등록한다.
- `thymeleaf-kit`은 공통 정적 자원·템플릿과 UI 검사에 사용한다. 블로그와 수집 플랫폼이 선택한다.
- `postgres-test-support`는 운영 PostgreSQL 전용 Flyway SQL을 적용하는 테스트에 사용한다. 블로그가 선택한다. 수집 플랫폼과 Agent Docs의 어댑터 테스트는 H2와 Flyway를 사용한다.
- `react-vite`는 `frontend/`의 고정 lockfile과 `pnpm check`를 사용해 `dist/`를 만들고 `bootJar`의 정적 자산으로 포함한다.
- `kotlin-cli`는 독립 `cli` 하위 프로젝트를 등록하고 앱의 `check`에서 CLI `check`를 실행한다. CLI의 `check`에는 단위 테스트와 설치본 실행이 포함된다.

Agent Docs는 `react-vite`와 `kotlin-cli`를 선택한다. [React 빌드](../apps/agent-docs/docs/frontend-architecture.md#명령) · [CLI 독립 설치](../apps/agent-docs/cli/README.md)
