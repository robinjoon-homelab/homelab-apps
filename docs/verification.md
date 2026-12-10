# 빌드와 이미지 검증

모든 명령은 JDK 25를 선택한 뒤 저장소 루트에서 실행한다. 앱별 Gradle 태스크는 [빌드 진입점](../README.md#빌드)을 사용한다. 앱의 테스트 결과·스니펫·REST Docs는 각 앱의 `apps/<id>/build/` 아래 `test-results/`, `generated-snippets/`, `docs/asciidoc/`에서 확인한다.

## CI와 로컬 이미지

[워크플로](../.github/workflows/ci.yml)는 PR의 병합 기준점과 소스 커밋, `main` push의 이전·새 커밋을 비교한다. 앱 변경은 해당 앱, 공통 변경은 영향을 받는 앱을 검증한다. 루트·앱의 README·AGENTS·CLAUDE와 `docs/` 아래 Markdown만 바뀌면 문서의 상대 경로를 검사하고 앱 빌드는 건너뛴다. 수동 실행은 등록된 모든 앱을 선택한다. CI는 PR에 배포 자격을 제공하지 않는다. 이미지와 캐시는 앱별로 구분하고 검증 보고서와 API 문서를 7일 보관한다.

```sh
python3 delivery/ci.py check-docs
python3 -m unittest discover -s delivery/tests -v
python3 -m unittest discover -s platform/thymeleaf-kit/scripts/tests -v
python3 delivery/ci.py select --event workflow_dispatch
```

로컬 이미지 검증에는 Docker가 필요하다. `APP`에 검증할 ID를 설정한다. `image-context`가 해당 앱의 JAR, Dockerfile, 신뢰 검사 소스와 .dockerignore만 준비하고 사용할 Java 이미지 버전을 출력한다.

```sh
APP=notion-blog  # 수집 플랫폼은 scraping-platform
./gradlew ":apps:${APP}:build"
git diff --exit-code
temp_dir=$(mktemp -d)
image_version=$(python3 delivery/ci.py image-context "$APP" "$temp_dir/context")
docker buildx build --platform linux/amd64 --pull --load \
  --build-arg "JAVA_IMAGE_VERSION=$image_version" -t "$APP:local" "$temp_dir/context"
bash delivery/verify-runtime-image.sh "$APP:local" "apps/$APP/build/libs/application.jar"
```

검사기는 이미지 안의 JAR와 빌드한 JAR의 SHA-256, 플랫폼, UID/GID, 런타임 신뢰 저장소를 확인한다. 블로그 Java 이미지 버전은 `25.0.5.1_2`, 수집 플랫폼은 `25`다. 앱별 최초 생성 설정은 `apps/<id>/deploy/bootstrap.json`에 있다. 모노레포의 push·수동 검증은 레지스트리에 이미지를 게시하거나 GitOps 선언을 갱신하지 않는다. [런타임 신뢰 검증](../delivery/security/README.md)

## 새 앱

[앱 목록](../delivery/apps.json)의 ID는 소문자 영숫자와 단어 사이 하이픈으로 쓴다. `imageRepository`, `javaImageVersion`, `capabilities`를 등록하면 [Gradle settings](../settings.gradle.kts)가 `:apps:<id>`를 포함한다. 앱은 자기 소스·테스트·Flyway·설정·산출물을 소유한다. 앱 간 Gradle 의존을 만들지 않는다.

- `architecture-tests`는 공통 ArchUnit·DDD·BC 검사기를 연결한다. 앱이 자기 루트 패키지·시작 클래스·BC·어그리게이트를 등록한다.
- `thymeleaf-kit`은 공통 정적 자원·템플릿과 UI 검사에 사용한다. 두 앱이 선택한다.
- `postgres-test-support`는 운영 PostgreSQL 전용 Flyway SQL을 적용하는 테스트에 사용한다. 현재 블로그가 선택하고 수집 플랫폼은 H2·Flyway를 사용한다.

화면과 CLI는 앱의 필요에 맞춰 구성한다. 향후 Agent Docs는 React/Vite의 `frontend/dist`를 Spring JAR의 `BOOT-INF/classes/static`에 담고, CLI는 따로 검증해 `installDist`로 설치할 수 있다. 프론트 변경은 프론트 검사와 서버 이미지 재생성으로, CLI 전용 변경은 CLI 검사와 설치본 검증으로 연결한다. 이번 이관 대상은 블로그와 수집 플랫폼 두 앱이다. [Agent Docs 패키징](https://github.com/robinjoon-homelab/agent-docs/blob/578b8d79dbb3a2da44d6a5f4fc3cfb2f5a9e28e6/build.gradle.kts#L206-L215) · [CLI 설치 계약](https://github.com/robinjoon-homelab/agent-docs/blob/578b8d79dbb3a2da44d6a5f4fc3cfb2f5a9e28e6/cli/README.md)
