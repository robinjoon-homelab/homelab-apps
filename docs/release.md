# 운영 배포와 롤백

두 앱의 초기 배포 모드는 `off`다. 앱마다 기존 배포를 종료하고 블로그, 수집 플랫폼 순서로 전환한다. 모드는 각 앱 디렉터리에 두므로 한 앱을 중지하거나 전환해도 다른 앱의 배포 대상 경로가 바뀌지 않는다. [블로그 모드](../apps/notion-blog/deploy/release-mode) · [수집 플랫폼 모드](../apps/scraping-platform/deploy/release-mode)

## 대상 선정

| 앱의 `deploy/release-mode` | `main` push | 해당 앱을 지정한 수동 실행 |
| --- | --- | --- |
| `off` 또는 파일 생략 | 검증만 | 운영 실행 거부 |
| `bootstrap` | 검증만 | `operation=bootstrap`으로 기존 워크로드에 첫 모노레포 이미지 반영 |
| `auto` | 미반영 경로가 있으면 릴리스 | `operation=rebuild`로 같은 SHA도 새 실행에서 재빌드 |

기본 수동 실행은 `operation=verify`, 앱 입력은 공란이다. 전체 앱을 검증한다. PR·포크·다른 브랜치에는 운영 자격을 발급하지 않는다. 두 앱이 모두 `off`면 하네스 조회·SMS 호출·레지스트리 게시 없이 기존 검증만 실행한다.

각 `auto` 앱의 하네스 `main:workloads/<app>/values.json`에서 컨테이너 `app`의 저장소와 태그 `sha-<40자리 SHA>-run-<실행 ID>-<시도>`를 읽는다. 그 SHA부터 후보까지 `git diff --no-renames --name-only -z`로 비교한다. `apps/<등록 앱>/` 아래 경로는 해당 앱, 나머지는 루트 Markdown과 `platform/`을 포함해 모든 활성 앱에 해당한다. 삭제·이동은 양쪽 경로를 고려한다. 운영 SHA가 모노레포의 해당 앱에 속해야 한다. 첫 수동 전환에서는 배포 후보의 조상으로 이관된 단일 앱 커밋도 허용한다.

배포 대상은 push 자체의 일반 검증 대상과 함께 빌드한다. 모든 검증이 성공하면 앱별 큐에서 최신 `main`의 등록·모드·변경과 하네스 태그를 다시 확인한다. 다른 앱만 앞섰으면 진행하고, 같은 앱·공통 경로가 앞섰거나 같은 소스 또는 더 새 소스가 이미 반영됐으면 건너뛴다. 판독할 수 없는 기준·분기된 이력·저장소 불일치는 실패 처리한다. [선택과 재확인](../delivery/release_policy.py) · [CI](../.github/workflows/ci.yml)

동일 SHA 수동 재빌드는 이미 배포된 실행의 재시도면 건너뛴다. 별도 실행이면 태그의 실행 ID·시도로 공개 실행 기록을 읽고, 같은 저장소·워크플로 ID·`main`·SHA에서 현재 실행의 `run_number`가 더 클 때만 게시한다. 기록이 없거나 신원을 확인할 수 없으면 중단한다.

## 한 앱씩 전환

1. 운영자가 SMS 관리 화면에서 아래 정책을 저장하고 `ACTIVE`를 확인한다. `zot`은 `REGISTRY_USERNAME`, `REGISTRY_PASSWORD`, `harness`는 `HARNESS_ACTIONS_TOKEN`을 제공한다. CI의 `REGISTRY_HOST`는 `registry.homelab.robinjoon.xyz`, `APP_NAME`은 등록 ID, `REGISTRY_IMAGE`는 등록부의 `imageRepository`다. 두 앱의 이미지 경로는 각각 `apps/notion-blog`, `apps/scraping-platform`이다. [SMS 관리](https://secrets.homelab.robinjoon.xyz/admin/repositories) · [OIDC 등록 절차](https://github.com/robinjoon-homelab/Simple-K3S-Herness/blob/main/docs/runbooks/load-ci-secrets.md)

   | SMS 항목 | 값 |
   | --- | --- |
   | 저장소 ID / 소유자 ID | `1490772404` / `328391212` |
   | 허용 ref / 이벤트 | `refs/heads/main` / `push`, `workflow_dispatch` |
   | 허용 워크플로 | `robinjoon-homelab/homelab-apps/.github/workflows/ci.yml@refs/heads/main` |

2. **블로그의 기존 저장소에서 새 운영 배포가 시작되지 않도록 중지한다.** 기존 저장소의 `master` 배포와 하네스 릴리스가 모두 종료될 때까지 기다린다. 하네스에서 이미 수락한 실행은 원래 CI를 취소해도 계속될 수 있다. 하네스의 두 앱 태그와 실행 중인 정상 digest를 기록하고, 대상 앱의 기존 설정·DB 마이그레이션과 복구할 태그의 호환성을 확인한다.

   ```bash
   APPS=robinjoon-homelab/homelab-apps
   HARNESS=robinjoon-homelab/Simple-K3S-Herness
   APP=notion-blog
   OLD=robinjoon-homelab/Notion-Blog
   # 출력된 실행은 종료 상태와 결과를 확인한다. 수집 전환 때 OLD와 APP을 바꾼다.
   active_runs() {
     for status in queued in_progress waiting requested pending; do
       gh api --paginate "repos/$1/actions/workflows/$2/runs?status=$status&per_page=100" \
         --jq '.workflow_runs[] | [.id,.status,.html_url] | @tsv' || return 1
     done
   }
   active_runs "$OLD" ci.yml
   active_runs "$HARNESS" release-workload-image.yml
   active_runs "$HARNESS" apply-workload.yml
   for app in notion-blog scraping-platform; do
     gh api -H 'Accept: application/vnd.github.raw+json' \
       "repos/$HARNESS/contents/workloads/$app/values.json?ref=main" |
       jq -e '.workload.containers[] | select(.name=="app") | .image'
     kubectl --context homelab -n "$app" get pods -l "app.kubernetes.io/name=$app" -o json |
       jq -r '.items[] | .status.containerStatuses[] | select(.name=="app") | [.image,.imageID,.ready] | @tsv'
   done
   ```

3. 블로그의 `apps/notion-blog/deploy/release-mode`만 `bootstrap`으로 바꿔 `main`에 반영한다. 기존 워크로드·이미지 저장소를 대조하고, 태그에서 읽은 40자리 SHA가 배포 후보의 조상인지 `git merge-base --is-ancestor "$DEPLOYED_SHA" "$CANDIDATE_SHA"`로 확인한다. 커밋이 없거나 분기됐으면 기존 운영 코드와 이력을 먼저 확인·이관한다. 조건이 맞으면 한 번 실행하고 요약에서 이미지 태그·manifest digest·하네스 실행 URL을 기록한다.

   ```bash
   gh workflow run ci.yml --repo "$APPS" --ref main -f operation=bootstrap -f app="$APP"
   ```

4. 아래 절차로 태그·Argo CD·Pod를 확인한다. 블로그에서는 기존 공개 글과 관리자 접근 정책을 확인하고 수집 플랫폼의 태그가 그대로인지 대조한다. 통과하면 블로그 모드를 `auto`로 바꿔 `main`에 반영한다. **모드 파일도 앱 경로이므로 이 push에서 블로그가 한 번 더 릴리스된다.** 이 실행의 새 태그와 digest도 확인한다. [블로그 운영 계약](../apps/notion-blog/docs/deployment.md)

5. `APP=scraping-platform`, `OLD=robinjoon-homelab/scraping-platform`으로 2~4단계를 반복한다. 수집 측 URL·DB·Secret 참조를 유지하고 기존 송신자의 정상 수신과 저장 이력, 블로그 태그를 확인한 뒤 수집 모드를 `auto`로 올린다. [수집 운영 계약](../apps/scraping-platform/docs/deployment.md)

## 운영 반영 확인

CI는 검증 job이 만든 `linux/amd64` 이미지를 같은 실행의 아티팩트에서 읽는다. 파일 체크섬과 앱·SHA·실행 레이블을 확인한다. 게시한 manifest의 config digest가 검증한 `docker save` 아카이브에서 해당 태그의 config 바이트를 해시한 값과 일치해야 릴리스를 요청한다. 하네스 원격 실행의 성공과 `main` 태그까지 확인한다. **실제 운영 성공은 운영자가 기존 읽기 권한으로 Argo CD의 Synced·Healthy, 대상 Pod의 Ready와 manifest digest 일치를 확인한 시점이다.** 클러스터 자격은 CI에 넣지 않는다.

`APP`, `HARNESS`는 위 값을 사용한다. `TAG`와 `DIGEST`는 확인할 실행 요약에 기록된 태그와 단일 플랫폼 manifest digest로 설정한다. 롤백 확인에는 복원 대상의 정상값을 쓴다. 각 명령이 성공해야 한다.

```bash
set -euo pipefail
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
- CI는 하네스 POST 전에 `release-intent-<app>`을 남긴다. 하네스 응답에서 받은 실행 ID가 성공하고 태그를 확인하면 `release-settled-<app>`을 남긴다. 취소·10분 대기 초과·응답 유실 때는 같은 앱의 다음 게시가 미해결 기록에서 멈춘다. 두 기록의 보관 요청은 90일이며 저장소의 보관 한도가 적용된다. 기다리는 동안 새로운 수동 릴리스를 보내지 않는다.
- **미해결 기록 복구.** 오류가 가리킨 모노레포 실행의 `release-intent-<app>`에서 이미지·digest를 확인한다. 하네스 실행 URL이 있으면 `gh run view <하네스-run-ID> --repo "$HARNESS"`로 확인한다. URL이 없으면 해당 시각의 `release-workload-image.yml` 실행에서 앱·태그 입력을 대조하고 대기 실행이 모두 끝날 때까지 기다린다. 하네스 `main`의 현재 태그와 실제 Pod를 확인한다. 결과를 확정한 뒤 운영자가 해당 모노레포 실행의 Artifacts 화면에서 **그 앱의 미해결 `release-intent-<app>` 하나만** 지운다. 이미 반영됐으면 재전송할 필요가 없다. 미반영이면 원인을 고치고 모드에 맞춰 새 실행을 시작한다.
- **롤백.** 대상 앱의 모드를 먼저 `off`로 바꿔 `main`에 반영한다. 해당 앱의 모노레포 실행과 기존 저장소 배포, 이미 수락된 하네스 실행·미해결 기록을 위 절차로 정리한다. 이전 이미지가 현재 DB 스키마와 호환되는지 확인한 뒤 `GOOD_TAG`에 직전 정상 태그를 넣고 한 번만 요청한다.

  ```bash
  gh workflow run release-workload-image.yml --repo "$HARNESS" --ref main \
    -f app="$APP" -f container=app -f tag="${GOOD_TAG:?직전 정상 태그}"
  ```

  복원한 태그·digest·Ready와 다른 앱의 태그를 대조한다. 원인 커밋을 수정하거나 되돌린 뒤, 복원한 태그가 모노레포 릴리스면 해당 앱을 `auto`로 복귀한다. 단일 앱 저장소의 태그로 복원했다면 `bootstrap`부터 다시 전환한다.
