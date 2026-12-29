# 빌드와 이미지 검증

모든 명령은 JDK 25를 선택한 뒤 저장소 루트에서 실행한다. 앱별 Gradle 태스크는 [빌드 진입점](../README.md#빌드)을 사용한다. 앱의 테스트 결과·스니펫·REST Docs는 각 앱의 `apps/<id>/build/` 아래 `test-results/`, `generated-snippets/`, `docs/asciidoc/`에서 확인한다.

## 로컬 동시 실행

[블로그](../apps/notion-blog/docs/development.md#실행-환경)·[수집 플랫폼](../apps/scraping-platform/docs/development.md#실행-환경)·[Agent Docs](../apps/agent-docs/docs/development.md#실행-환경)의 개발 설정을 별도 터미널에 준비한다. 블로그의 PostgreSQL 등 앱별 데이터소스 설정을 다른 터미널에 넘기지 않는다. Agent Docs의 OAuth 콜백은 선택한 로컬 공개 주소에 맞춘다. 아래 명령을 한 줄씩 각각의 터미널에서 실행한다. [아키텍처 예제](../samples/architecture/README.md#실행)는 `127.0.0.1:9090`과 전용 메모리 H2를 사용한다.

```sh
SERVER_PORT=8080 ./gradlew :apps:notion-blog:bootRun
PORT=8081 ./gradlew :apps:scraping-platform:bootRun
PORT=8082 AGENT_DOCS_PUBLIC_URL=http://localhost:8082 ./gradlew :apps:agent-docs:bootRun
./gradlew :samples:architecture:bootRun
```

수집 플랫폼과 Agent Docs의 기본 H2 경로는 모두 `./data/application`이다. JAR를 직접 실행할 때 두 앱이 같은 DB를 열지 않도록 각각의 앱 디렉터리를 작업 경로로 쓴다. 같은 앱의 `bootRun`은 먼저 종료한다.

```sh
(cd apps/scraping-platform && PORT=8081 java -jar build/libs/application.jar)
(cd apps/agent-docs && PORT=8082 AGENT_DOCS_PUBLIC_URL=http://localhost:8082 java -jar build/libs/application.jar)
```

## CI와 로컬 이미지

PR 소스 검증은 병합 기준점과 소스 커밋 사이의 변경 경로를 소스 SHA의 앱 등록부에 적용한다. GitHub 병합 커밋의 파일 트리가 소스와 다르면 PR 이벤트의 대상 브랜치 SHA와 병합 SHA를 비교한다. 이때는 병합 커밋의 경로와 등록부로 앱을 골라 병합 SHA에서 검증한다. 추가 체크 이름에는 `(merge)`가 붙는다. 같은 PR의 새 실행은 이전 실행을 취소한다. [워크플로](../.github/workflows/ci.yml)

각 트리의 [변경 경로](../delivery/ci.py)에 해당하는 검사를 합친다. 이동은 삭제와 추가로 나눠서 양쪽을 검사한다.

| 변경 경로 | 기본 검증 |
| --- | --- |
| 등록 앱의 서버·화면·테스트·REST Docs | 해당 앱의 전체 빌드와 이미지 검사. Agent Docs는 React 자산을 포함한다. |
| `apps/agent-docs/client/**`·`.github/workflows/agent-docs-client.yml` | [전용 워크플로](../.github/workflows/agent-docs-client.yml)에서 네이티브 테스트와 APK·DMG 검증. 함께 바뀐 서버·공통 경로는 기존 규칙으로 검사한다. |
| `kotlin-cli` 앱의 `apps/<id>/cli/**` | CLI `check`로 테스트·설치본 `help` 실행. 같은 앱의 전체 빌드가 선택되면 그 안에서 실행한다. |
| `samples/architecture/**` | 예제의 빌드·테스트·REST Docs·UI 검사. 운영 이미지 행렬에 넣지 않는다. |
| `platform/**` | 선택 모듈은 해당 SHA의 `capabilities`에 등록된 앱을 검사한다. `thymeleaf-kit`·`h2-test-support`·`admin-login` 변경은 예제도 검사한다. `server-versions`·`quality-rules`·`architecture-tests`·`design-tokens`·`design-systems`는 모든 앱과 예제를 검사한다. |

공통 빌드·루트·미분류 경로, 비교 기준을 읽을 수 없는 push와 수동 `operation=verify`는 전체 앱과 예제, `build-logic`의 TestKit 및 워크플로 조건을 검사한다. 루트·등록 앱의 `README.md`·`AGENTS.md`·`CLAUDE.md`와 `docs/**/*.md`만 바뀐 PR은 안내 문서 링크와 Python 도구 검사로 끝난다. 예제의 같은 안내 문서와 CLI의 `README.md`는 링크 검사와 해당 모듈 검사를 함께 받는다.

`main` push는 위 검증에 하네스의 마지막 반영 이후 배포해야 하는 앱의 전체 빌드와 이미지 검사를 추가한다. 공통 경로와 안내 문서에도 [운영 대상 선정](release.md#대상-선정)을 적용한다. 수동 `operation=rebuild`는 지정한 활성 앱만 전체 빌드한다.

`select --plan`에서 `targets`는 앱·CLI 검증 목록이다. `revisions`에는 소스와 병합 트리별 SHA 및 예제(`sample`)·빌드 도구(`buildLogic`) 검사 여부가 들어간다. 전체 검증과 `ai-client`·`server-versions`·`quality-rules` 변경 시 해당 트리에 AI 모듈이 있으면 `aiClient`를 켜 소비 앱이 없어도 모듈을 검사한다. 선택된 검사가 하나라도 실패하면 릴리스하지 않는다.

선택·검증 작업은 `contents: read` 권한을 쓴다. 로컬 이미지에는 빌드한 커밋 SHA, 앱 ID, 실행 ID와 시도를 기록한다. Docker 빌드는 앱별 `main-<id>` 캐시를 읽고 `main`의 push·수동 실행에서만 갱신한다. 보고서 이름에는 검증 모드(`source` 또는 `merge`)와 커밋 SHA가 들어가며 앱 보고서에는 앱 ID도 포함한다. 검증 보고서와 API 문서는 7일 보관한다.

워크플로 조건 테스트에는 Node.js 20 이상과 npm을 쓴다. 잠긴 의존성을 별도로 설치한다.

```sh
python3 delivery/ci.py check-docs
python3 -m unittest discover -s delivery/tests -v
python3 -m unittest discover -s platform/thymeleaf-kit/scripts/tests -v
(cd delivery/tests/workflow && npm ci --ignore-scripts --no-audit --no-fund && node --test)
python3 delivery/ci.py select --plan --event workflow_dispatch
./gradlew -p build-logic check
./gradlew :samples:architecture:build
```

의존성이 바뀌면 `./gradlew verifyRuntimeClasspath verifyTestRuntimeClasspath --write-locks`로 잠금을 갱신하고 [버전과 산출물](architecture.md#빌드와-실행-경계)을 대조한다. 설정 캐시는 같은 빌드 명령에 `--configuration-cache`를 붙여 두 번 실행하고 두 번째 실행의 재사용 여부를 확인한다. REST Docs는 테스트 스니펫을 입력으로 사용해 별도 AsciidoctorJ CLI에서 생성한다.

로컬 이미지 검증에는 Docker가 필요하다. `APP`에 검증할 ID를 설정한다. `image-context`가 해당 앱의 JAR, Dockerfile, 신뢰 검사 소스와 .dockerignore만 준비하고 사용할 Java 이미지 버전을 출력한다.

```sh
APP=agent-docs  # notion-blog, scraping-platform, flowbook, toss-trading도 가능
./gradlew ":apps:${APP}:build"
git diff --exit-code
temp_dir=$(mktemp -d)
image_version=$(python3 delivery/ci.py image-context "$APP" "$temp_dir/context")
docker buildx build --platform linux/amd64 --pull --load \
  --build-arg "JAVA_IMAGE_VERSION=$image_version" -t "$APP:local" "$temp_dir/context"
bash delivery/verify-runtime-image.sh "$APP:local" "apps/$APP/build/libs/application.jar"
```

검사기는 이미지 안의 JAR와 빌드한 JAR의 SHA-256, 플랫폼, UID/GID, 런타임 신뢰 저장소를 확인한다. 블로그·Agent Docs·Flowbook·SOXL 모의매매의 Java 이미지 버전은 `25.0.5.1_2`, 수집 플랫폼은 `25`다. 앱별 최초 생성 설정은 `apps/<id>/deploy/bootstrap.json`에 있다. 운영 릴리스는 기존 워크로드의 이미지 태그만 바꾼다. [런타임 신뢰 검증](../delivery/security/README.md)

## 새 앱

[앱 목록](../delivery/apps.json)의 ID는 소문자 영숫자와 단어 사이 단일 하이픈으로 1~50자다. 각 항목은 `imageRepository`(태그 없는 경로, 최대 253자), `javaImageVersion`(숫자와 구분자 `.`·`_`로 쓴 문자열), `capabilities`(선택 기능 이름 배열)만 포함한다. 중복 키·기능, 알 수 없는 기능과 누락 필드는 거절한다. [Gradle settings](../settings.gradle.kts)와 CI가 등록된 앱·CLI와 각 `build.gradle.kts`의 위치를 대조한다. 앱은 자기 소스·테스트·Flyway·설정·산출물을 소유한다. 앱 간 Gradle 의존을 만들지 않는다.

`apps/<id>/deploy/release-mode`를 생략하면 새 앱은 검증 전용(`off`)이다. 운영 전환 전에 하네스에 같은 이름·이미지 경로의 워크로드가 있어야 한다.

서버와 예제에 [ArchUnit·DDD·BC·Spring Modulith 검사](architecture.md#자동-검사와-완료-조건)를 기본 적용한다. `architecture-tests`를 선택 기능으로 적지 않는다. 각 모듈은 자기 시작 클래스와 BC·어그리게이트를 등록한다. 공통 모듈을 추가할 때는 [CI 소비자 선택](../delivery/ci.py)과 [검증 사례](../delivery/tests/test_ci.py)도 함께 갱신한다.

- `thymeleaf-kit`은 공통 정적 자원·템플릿과 UI 검사에 사용한다. 블로그·수집 플랫폼·[SOXL 모의매매](../apps/toss-trading/README.md)·독립 예제가 선택한다.
- `postgres-test-support`는 PostgreSQL 전용 SQL을 검증한다. `h2-test-support`는 H2와 Flyway로 어댑터 테스트를 준비한다.
- `admin-login`은 블로그·수집 플랫폼·SOXL 모의매매의 공통 비밀번호 로그인과, Flowbook까지 네 앱의 [중앙 로그인](central-login.md)을 연결한다. 네 앱은 `loginTestContracts` 산출물을 `testImplementation`으로만 추가한다. 각 앱이 시계·잠금 상태·보안 체인을 따로 만든다.
- `ai-client`는 [텍스트 생성 클라이언트](#ai-클라이언트)를 연결한다. 선택하지 않은 앱에는 모델 SDK가 추가되지 않는다.
- `react-vite`는 `frontend/`의 고정 lockfile과 `pnpm check`를 사용해 `dist/`를 만들고 `bootJar`의 정적 자산으로 포함한다.
- `kotlin-cli`는 독립 `cli` 하위 프로젝트를 등록하고 앱의 `check`에서 CLI `check`를 실행한다. 관례 플러그인은 CLI의 단위 테스트와 설치본 파일 대조를 `check`에 연결한다. 설치본의 `help` 실행은 CLI의 `build.gradle.kts`에서 `check`에 연결한다. 현재 이 기능을 선택한 앱은 없다.

Agent Docs는 `react-vite`·`h2-test-support`를, Flowbook은 `react-vite`·`postgres-test-support`를 선택한다. [Agent Docs의 React 빌드](../apps/agent-docs/docs/frontend-architecture.md#명령), [Flowbook의 React 빌드](../apps/flowbook/docs/frontend.md#명령)

### AI 클라이언트

1. [앱 등록부](../delivery/apps.json)에서 필요한 서버의 `capabilities`에 `ai-client`를 넣고 해당 앱의 런타임·테스트 잠금을 Gradle로 갱신한다. 앱별 Spring AI 스타터는 추가하지 않는다.
2. [의존 경계](architecture.md#공통-ai-클라이언트)에 따라 앱 설정에서 `LLM_API_KEY`를 받아 `AiClient.gateway(apiKey)`를 한 번 조립한다. 벤더 키 대신 앱의 가상 키를 사용한다. 주소는 `https://llm.internal:18443/v1`로 고정하고 하네스의 JVM 프록시와 신뢰 저장소를 유지한다.
3. 출력 어댑터에서 다음과 같이 요청하고 결과의 `text`, 응답 모델 `model`, `inputTokens`와 `outputTokens`를 필요한 업무 타입으로 변환한다.

```kotlin
val result = client.generate(
    AiRequest(
        model = AiPresets.research,
        prompt = question,
        options = AiOptions(effort = ReasoningEffort.HIGH, maxOutputTokens = 2048),
    ),
)
```

`fast`·`smart`는 Claude로 전환될 수 있어 Claude 직접 지정과 함께 Chat Completions를 사용한다. `research`는 Responses로 보내며 웹 검색은 `webSearch = true`로 명시할 때만 요청한다. 직접 지정한 OpenAI 텍스트 모델은 Responses를 우선한다. Chat 전용 모델이나 `stopSequence`를 쓴 호환 모델은 Chat Completions를 사용한다. 목록 밖 모델은 `openai/<ID>`·`anthropic/<ID>`로 지정한다. 실제 지원 옵션과 권한은 모델별로 확인한다.

알려진 경로 충돌이나 잘못된 입력은 전송 전에 `IllegalArgumentException`으로 거절한다. `fast`·`smart`만 HTTP 429 또는 5xx에 같은 프리셋으로 한 번 더 요청한다. 직접 지정과 `research`는 재시도하지 않는다. 게이트웨이 오류와 미완료·빈 응답은 `AiException`으로 처리한다. 입력 원문과 키를 기록하지 않는다.

제한 시간은 시도당 Chat Completions 60초, Responses 180초다. 필요한 요청에만 `AiOptions(timeout = Duration.ofMinutes(5))`처럼 지정한다. 프리셋 재시도는 새 시도이며 클라이언트 시간 초과만으로는 다시 보내지 않는다. 시간 초과가 벤더 작업 중단이나 과금 취소를 보장하지 않는다.

오류는 메시지 대신 `AiException.reason`으로 분기한다. `TIMEOUT`은 시간 초과, `HTTP`는 `statusCode`가 있는 실패다. 잘린 응답(`TRUNCATED`)과 필터링된 응답(`FILTERED`)을 정상 텍스트로 쓰지 않는다. 앱 테스트는 `AiClient { throw AiException(AiFailure.HTTP, 429) }`처럼 대체할 수 있다.

`./gradlew :platform:ai-client:build`로 모의 서버에서 경로·인증 헤더·본문·재시도·제한 시간·오류를 검증한다. 테스트에서는 운영 주소와 실제 키를 사용하지 않는다.
