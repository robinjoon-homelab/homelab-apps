# 운영 배포와 롤백

`auto` 앱의 변경을 `main`에 병합하면 CI가 현재 운영 태그와 병합 커밋을 비교해 해당 앱을 자동 배포한다. 모드는 각 앱 디렉터리에 둔다. [블로그 모드](../apps/notion-blog/deploy/release-mode) · [수집 플랫폼 모드](../apps/scraping-platform/deploy/release-mode) · [Agent Docs 모드](../apps/agent-docs/deploy/release-mode) · [Flowbook 모드](../apps/flowbook/deploy/release-mode) · [SOXL 모의매매 모드](../apps/toss-trading/deploy/release-mode)

## 대상 선정

| 앱의 `deploy/release-mode` | `main` push | 해당 앱을 지정한 수동 실행 |
| --- | --- | --- |
| `off` 또는 파일 생략 | 검증만 | 운영 실행 거부 |
| `bootstrap` | 검증만 | `operation=publish-initial`로 이미지 한 개만 게시 |
| `auto` | 미반영 경로가 있으면 릴리스 | `operation=rebuild`로 같은 SHA도 새 실행에서 재빌드 |

기본 수동 실행은 `operation=verify`, 앱 입력은 공란이다. [전체 검증](verification.md#ci와-로컬-이미지)을 실행한다. PR·포크·다른 브랜치에는 운영 자격을 발급하지 않는다. 모든 앱이 `off`면 하네스 조회·SMS 호출·레지스트리 게시 없이 기존 검증만 실행한다.

각 `auto` 앱의 하네스 `main:workloads/<app>/values.json`에서 컨테이너 `app`의 저장소와 태그 `sha-<40자리 SHA>-run-<실행 ID>-<시도>`를 읽는다. 그 SHA부터 후보까지 `git diff --no-renames --name-only -z`로 비교한다. 삭제·이동은 양쪽 경로를 고려한다.

- `samples/architecture/**`, `kotlin-cli` 앱의 `apps/<id>/cli/**`, `apps/agent-docs/client/**`, `.github/workflows/agent-docs-client.yml`은 서버 비교에서 제외한다. 앞선 변경이 모두 반영된 상태에서 이 경로만 변경하면 서버 배포는 0건이다. 예제는 운영 앱·이미지·SMS·레지스트리·하네스에 등록하지 않는다.
- `apps/<등록 앱>/`의 그 밖의 변경은 안내 문서를 포함해 해당 앱에만 적용한다. 예제와 서버 사이에서 파일을 이동하면 양쪽을 검증하고 해당 서버를 배포한다.
- 나머지 경로는 루트 Markdown, 선택형 `platform/` 모듈, 미분류 경로를 포함해 모든 활성 앱에 적용한다. 예제를 처음 분리하는 변경에는 공통 빌드와 CI 수정이 포함돼 세 앱을 모두 검증·배포한다.

운영 SHA의 앱 등록과 이미지 저장소가 일치해야 한다. 이력이 단일 앱 저장소에서 시작하면 기존 이미지가 등록된 저장소와 일치하고 운영 SHA가 후보의 조상일 때 첫 자동 배포를 진행한다. 과거 `bootstrap` 모드 또는 명시적 `architecture-tests` 기능을 쓴 운영 SHA도 비교 기준으로 읽는다. 새 배포 대상은 현재 등록부의 `auto` 앱으로 한정한다.

이전 서버·프런트엔드 변경이 미반영 상태면 예제·CLI·네이티브 클라이언트나 그 전용 워크플로만 수정한 다음 push에서도 해당 앱 전체와 이미지를 검증하고 배포한다. 대상 앱을 지정한 수동 재빌드도 전체 앱 이미지를 검증한다.

`auto` 앱은 선택한 검증이 모두 성공하면 앱별 큐에서 최신 `main`의 등록·모드·변경과 하네스 태그를 다시 확인한다. 다른 앱·CLI·예제·네이티브 클라이언트와 그 전용 워크플로 변경만 앞섰으면 대기 중인 서버 후보를 계속 처리한다. 같은 서버·공통 경로가 앞섰거나 같은 소스 또는 더 새 소스가 이미 반영됐으면 자동 배포를 건너뛴다. 판독할 수 없는 기준·분기된 이력·저장소 불일치는 실패 처리한다. [선택과 재확인](../delivery/release_policy.py) · [CI](../.github/workflows/ci.yml)

동일 SHA 수동 재빌드는 이미 배포된 실행의 재시도면 건너뛴다. 별도 실행이면 태그의 실행 ID·시도로 공개 실행 기록을 읽고, 같은 저장소·워크플로 ID·`main`·SHA에서 현재 실행의 `run_number`가 더 클 때만 게시한다. 기록이 없거나 신원을 확인할 수 없으면 중단한다.

## `main` 병합과 첫 배포

워크로드가 없는 새 앱은 다음 순서로 첫 이미지를 게시한다. SOXL 모의매매의 실행용 Secret과 시세 권한은 [앱별 첫 배포](../apps/toss-trading/README.md#첫-배포)에서 확인한다.

1. `apps/<app>/deploy/release-mode`에 `bootstrap`을 기록하고 PR 검증 후 `main`에 병합한다.
2. `APP`에 등록된 앱 ID 하나를 지정하고 `gh workflow run ci.yml --repo robinjoon-homelab/homelab-apps --ref main -f operation=publish-initial -f app="$APP"`을 실행한다. CI는 해당 앱 전체와 이미지를 검증하고 앱별 큐에서 최신 `main`의 등록·모드·변경을 재확인한다. `zot` 자격만 로드하며 하네스 태그를 읽거나 변경하지 않는다.
3. 실행 요약과 `release-settled-<app>`에서 불변 태그와 검증된 manifest digest를 확인한다. 게시 후 검증에 실패하면 새 실행에서 새 태그로 다시 게시할 수 있다. 검증에 성공한 이미지로 배포 API에서 워크로드를 별도 생성하고 아래 운영 반영을 확인한 뒤 모드를 `auto`로 전환한다.

기존 워크로드의 자동 배포 절차는 다음과 같다.

1. 운영 변경을 PR로 검증하고 `main`에 병합한다. 기존 앱을 처음 이관할 때는 이전 저장소의 배포와 이미 수락된 하네스 실행을 마친 뒤 운영 태그·digest를 기록한다. 하네스에 같은 앱 이름과 등록 이미지 경로가 있어야 하며 운영 SHA가 병합 이력에 포함돼야 한다.
2. CI의 `Release <app>`에서 검증 이미지의 불변 태그·manifest digest와 하네스 실행 URL을 확인한다. 빌드나 배포가 실패하면 수정 커밋을 병합한다. 다음 실행은 현재 하네스 태그에서 미반영 변경을 다시 계산하므로 이전 실행의 실패나 아티팩트가 후속 병합의 배포를 막지 않는다.
3. 아래 명령과 앱별 정상 동작을 확인한다. 앱 하나만 바꿨으면 다른 앱의 기존 태그도 대조한다. [블로그 운영 계약](../apps/notion-blog/docs/deployment.md) · [수집 운영 계약](../apps/scraping-platform/docs/deployment.md) · [Agent Docs 운영 계약](../apps/agent-docs/docs/deployment.md#배포-확인) · [Flowbook 배포 준비](../apps/flowbook/README.md#배포-준비)

모노레포 CI의 기존 SMS 정책은 저장소 ID `1490772404`, 소유자 ID `328391212`, `refs/heads/main`의 `push`·`workflow_dispatch`, 워크플로 `robinjoon-homelab/homelab-apps/.github/workflows/ci.yml@refs/heads/main`으로 제한한다. `zot`은 레지스트리 자격, `harness`는 하네스 호출 자격을 제공한다. [OIDC 운영 계약](https://github.com/robinjoon-homelab/Simple-K3S-Herness/blob/main/docs/runbooks/load-ci-secrets.md)

## 운영 반영 확인

CI는 검증 job이 만든 `linux/amd64` 이미지를 같은 실행의 아티팩트에서 읽는다. 파일 체크섬과 앱·SHA·실행 레이블을 확인한다. 게시한 manifest의 config digest가 검증한 `docker save` 아카이브에서 해당 태그의 config 바이트를 해시한 값과 일치해야 릴리스를 요청한다. 하네스 원격 실행의 성공과 `main` 태그까지 확인한다. **실제 운영 성공은 운영자가 기존 읽기 권한으로 Argo CD의 Synced·Healthy, 대상 Pod의 Ready와 manifest digest 일치를 확인한 시점이다.** 클러스터 자격은 CI에 넣지 않는다.

`APP`은 확인할 앱 ID로 설정한다. `TAG`와 `DIGEST`는 확인할 실행 요약에 기록된 태그와 단일 플랫폼 manifest digest로 설정한다. 롤백 확인에는 복원 대상의 정상값을 쓴다. 각 명령이 성공해야 한다.

```bash
set -euo pipefail
APPS=robinjoon-homelab/homelab-apps
HARNESS=robinjoon-homelab/Simple-K3S-Herness
: "${TAG:?실행 요약의 이미지 태그}" "${DIGEST:?실행 요약의 sha256:...}"
REPO="registry.homelab.robinjoon.xyz/apps/$APP"
k=(kubectl --context homelab)
argo=$("${k[@]}" -n argocd get application "$APP" -o json)
revision=$(jq -er 'select(.status.sync.status=="Synced" and .status.health.status=="Healthy") |
  .status.sync.revision | select(test("^[0-9a-f]{40}$"))' <<< "$argo")
for ref in main "$revision"; do
  gh api -H 'Accept: application/vnd.github.raw+json' "repos/$HARNESS/contents/workloads/$APP/values.json?ref=$ref" |
    jq -e --arg repo "$REPO" --arg tag "$TAG" \
      '[.workload.containers[] | select(.name=="app") | .image] == [{repository:$repo, tag:$tag}]'
done
"${k[@]}" -n "$APP" rollout status "deployment/$APP" --timeout=10m
"${k[@]}" -n "$APP" get pods -l "app.kubernetes.io/name=$APP" -o json |
  jq -e --arg image "$REPO:$TAG" --arg digest "$DIGEST" '
    [.items[] | select(.metadata.deletionTimestamp==null)] |
    length>0 and all(.[];
      any(.status.conditions[]; .type=="Ready" and .status=="True") and
      any(.spec.containers[]; .name=="app" and .image==$image) and
      any(.status.containerStatuses[]; .name=="app" and .ready and
        ((.imageID | split("@") | last) == $digest)))'
```

Argo가 직전 리비전을 보고 있으면 동기화를 기다렸다가 조회를 반복한다. 태그가 기록됐어도 digest·Ready 검사가 실패하면 롤아웃 실패로 다룬다. 런타임이 manifest 대신 config ID만 표시하면 해당 노드에서 기존 읽기 권한으로 `crictl inspecti <imageID>`의 `status.repoDigests`에 `$REPO@$DIGEST`가 있는지 대조한다.

## 실패 복구와 앱별 롤백

- 빌드나 게시만 실패하면 하네스 태그는 이전 상태다. 실패 job 재실행은 같은 실행의 검증 이미지(7일 보관)를 쓴다. 이미지가 만료됐으면 새 실행에서 다시 검증한다. 대기 실행이 취소돼 최신 태그가 미반영됐거나 동일 SHA에서 외부 베이스를 갱신하려면 대상 `auto` 앱 하나에 `gh workflow run ci.yml --repo "$APPS" --ref main -f operation=rebuild -f app="$APP"`을 쓴다.
- CI는 하네스에 배포를 한 번 요청한다. 수락되면 응답의 실행 ID와 하네스 `main`의 앱 태그를 10초 간격으로 최대 60회 확인한다. 연결 실패·시간 초과·HTTP 408/429/5xx 또는 수락한 실행 ID 조회의 HTTP 404는 전체 확인 과정에서 최대 두 번 재시도한다. 워크로드 조회의 HTTP 404는 즉시 실패한다. 권한 오류나 실패로 끝난 하네스 실행은 즉시 보고한다. POST 응답이 유실되면 같은 요청을 자동 재전송하지 않는다.
- 하네스가 수락한 실행은 원래 CI가 끝나도 계속될 수 있다. 해당 실행 URL과 현재 태그·Pod digest로 결과를 확인한다. 성공한 CI의 `release-settled-<app>`은 게시한 이미지와 digest 확인용이며 보관 요청은 90일이다.
- **롤백.** 대상 앱의 모드를 먼저 `off`로 바꿔 `main`에 반영한다. 해당 앱의 모노레포 배포와 이미 수락된 하네스 실행이 끝났는지 확인한다. 이전 이미지가 현재 DB 스키마와 호환되는지 확인한 뒤 `GOOD_TAG`에 직전 정상 태그를 넣고 한 번만 요청한다.

  ```bash
  gh workflow run release-workload-image.yml --repo "$HARNESS" --ref main \
    -f app="$APP" -f container=app -f tag="${GOOD_TAG:?직전 정상 태그}"
  ```

  복원한 태그·digest·Ready와 다른 앱의 태그를 대조한다. 원인을 수정하거나 되돌린 커밋과 대상 앱의 `auto` 모드를 `main`에 반영한다.
