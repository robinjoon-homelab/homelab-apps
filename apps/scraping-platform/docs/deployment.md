# 수집 플랫폼 운영 계약

모노레포의 [앱 배포 모드](../deploy/release-mode)는 `auto`다. 이 앱 또는 공통 경로의 변경을 `main`에 병합하면 검증을 통과한 이미지가 배포된다. [자동 배포·운영 반영 확인·롤백](../../../docs/release.md) 아래 기존 저장소 자료는 전환 전 운영 기준이다. [기존 워크플로](https://github.com/robinjoon-homelab/scraping-platform/blob/d88e52f5da06573b2e90474807a17625081bb15a/.github/workflows/ci.yml) · [기존 배포 절차](https://github.com/robinjoon-homelab/scraping-platform/blob/d88e52f5da06573b2e90474807a17625081bb15a/docs/deployment.md) · [기존 생성 설정](https://github.com/robinjoon-homelab/scraping-platform/blob/d88e52f5da06573b2e90474807a17625081bb15a/.github/deployment.json)

## 배포 없이 검증

저장소 루트에서 `./gradlew :apps:scraping-platform:build`를 실행한다. 이미지가 필요하면 [앱별 이미지 검증](../../../docs/verification.md#ci와-로컬-이미지)의 `APP`을 `scraping-platform`으로 지정한다. 다음 명령은 최초 생성 요청을 로컬에 출력한다.

```sh
APP_NAME=scraping-platform REGISTRY_HOST=registry.homelab.robinjoon.xyz \
  REGISTRY_IMAGE=apps/scraping-platform python3 delivery/deploy.py plan
```

## 기존 배포 설정

기존 저장소는 운영 브랜치 `master`와 기존 워크플로에 등록된 SMS 권한으로 `zot`·`harness` 자격을 받는다. 배포 변수는 `HOMELAB_APP_NAME=scraping-platform`, `HOMELAB_REGISTRY_HOST=registry.homelab.robinjoon.xyz`, `HOMELAB_REGISTRY_IMAGE=apps/scraping-platform`다. 앱 이름은 소문자 영숫자와 하이픈 1~50자이며 시작과 끝은 영숫자다. 레지스트리는 포트·경로·스킴이 없는 정규 호스트 또는 `localhost`이고 이미지 경로에는 호스트·태그를 넣지 않는다. 기존 저장소는 Template repository 설정을 끄고 비밀값은 Variables·코드에 저장하지 않는다. SMS 거절을 별도 자격으로 우회하지 않는다.

## 컨테이너와 DB 계약

- `apps/scraping-platform/build/libs/application.jar`, JRE 25, 컨테이너 포트 **8080**, 비루트 UID/GID `10001`, `linux/amd64`를 유지한다.
- `prod`의 내부 관리 포트 `9091`에서는 Alloy의 `GET /actuator/prometheus`만 인증 없이 허용한다. 이 포트를 Ingress에 연결하지 않는다.
- `prod`에서 PostgreSQL을 사용하고 `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`를 설정한다. H2로 대체하지 않는다.
- 앱 JVM에 힙·OOM 옵션을 임의로 추가하거나 하네스 메모리 제한을 바꾸지 않는다.
- Kubernetes 프로브 연결을 보고할 때는 실제 워크로드 설정을 확인한다.
- [접근 제어](../README.md#사용-범위)를 구현하기 전에는 공개 앱에 실제 사용자 데이터를 넣지 않는다.
- 이미지 빌드에서 eMudhra 관련 루트 4종을 JVM·OS 신뢰 저장소에서 제거하고 [런타임 신뢰 검증](../../../delivery/security/README.md)을 통과시킨다. 사용자 지정 신뢰 저장소나 인증서 마운트는 별도로 검증하며 TLS·호스트명 검증을 끄지 않는다.
- 기존 저장소의 CI는 PR에서도 `linux/amd64` 앱 이미지를 빌드·검증한다. 배포 작업은 검증된 이미지 아티팩트의 커밋 SHA를 확인한 뒤 같은 이미지를 게시하며 다시 빌드하지 않는다. 템플릿 저장소의 배포 생략과 PR 자격 증명 격리를 유지한다.

## 기존 배포 확인

기존 워크플로가 만든 불변 태그, 하네스 실행 결과, 실제 앱과 `/actuator/health` 응답을 대조한다. 실패 후 재시도 전 현재 태그와 실행 상태를 확인한다. [운영 앱](https://scraping-platform.homelab.robinjoon.xyz) · [운영 선언](https://github.com/robinjoon-homelab/Simple-K3S-Herness/blob/203385989b2c0f308f9f390cecf79719dc2e6f2f/workloads/scraping-platform/values.json)

## 최초 워크로드 생성 설정

- [최초 생성 설정](../deploy/bootstrap.json)은 논리 DB `scraping_platform`의 prod·DB 자격(`shared-db-app`), 관리자 계정(`scraping-platform-admin`), 입력 토큰(`scraping-platform-ingest`)의 Secret 참조를 보존한다. 외부 DB 출력 자격을 저장할 때는 [암호화 키와 과거 요청의 자격 계약](homelab.md)을 따른다. [공통 생성 도구](../../../delivery/deploy.py)의 `identity`·`default_environment`와 위 `plan` 출력에서 기본값을 확인한다.
- 허용 필드는 `database`, `host`, `env`, `serviceAccountName`이다. **최초 생성에만 적용**하며 기존 앱의 설정 변경은 하네스에서 처리한다. 앱 이름을 바꿔 데이터 이전을 대신하지 않는다.
- `env`에는 **교체할 전체 목록**을 쓰고 prod·DB 설정을 포함한다. URL의 DB명은 `database`와 맞추며, `DB_HOST`는 설정하지 않고 `DB_PORT`는 이를 참조하는 URL보다 먼저 선언한다.
- 비밀값은 `secretKeyRef`로 지정한다. 참조할 Secret·ServiceAccount를 먼저 준비하고 `plan`으로 최종 설정을 확인한다.
- `ADMIN_USERNAME`과 `ADMIN_PASSWORD`는 `env`의 `secretKeyRef`로 전달한다. `env`는 전체 교체 목록이므로 위 prod·DB 항목도 함께 쓴다. 기존 앱은 같은 두 변수를 하네스에서 설정한다. 설정하지 않으면 앱은 기동하고 [화면은 닫힌다](frontend.md#관리자-자격과-닫힘-동작).
