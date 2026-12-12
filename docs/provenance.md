# 이관 출처

블로그·수집 플랫폼은 2026-12-10 12:57 KST에 재확인한 이관 기준 `aaf5f14aff6407ecfd3da469c9c6c2cf2b9111f7`을 사용했다. 세 앱의 이력은 squash 없이 병합했다. 원래 SHA는 이 저장소의 `git show <SHA>`로 조회할 수 있다.

| 앱 | 원본과 수용한 변경 |
| --- | --- |
| 블로그 | [배포 커밋 638ecaa](https://github.com/robinjoon-homelab/Notion-Blog/commit/638ecaa9287da3080c4554abb52ab80cc6e2ec5c)를 포함한 로컬 통합 커밋 `b8a30fb6891438a69a59b39539b9c3ceafcb726d`의 트리를 그대로 가져왔다. |
| 수집 플랫폼 | [배포 커밋 d88e52f](https://github.com/robinjoon-homelab/scraping-platform/commit/d88e52f5da06573b2e90474807a17625081bb15a)를 가져온 뒤 검증된 `HomelabAdapterApiDocumentationTest.kt`와 `RequestSnapshotJsonTest.kt` 두 파일의 변경만 이관 커밋에 수용했다. |
| Agent Docs | [운영 커밋 578b8d7](https://github.com/robinjoon-homelab/agent-docs/commit/578b8d79dbb3a2da44d6a5f4fc3cfb2f5a9e28e6)의 트리를 `ce16fde34067efb11b02f861df9b3da6e9d4e9f8`에 그대로 이관한 뒤 공통 빌드·검사·배포에 연결했다. |

템플릿의 검증 기준은 [f9fd81c](https://github.com/robinjoon-homelab/kotlin-springboot-exposed-template/commit/f9fd81c77d965f4d71d26b8fd2bdc236bbd2b912)이다. 로컬 개선 커밋 `5593b36ae88a057c80c2b3684419b1339e52f275`에서 PostgreSQL 전용 마이그레이션과 실제 HTTP 응답·로그의 민감값 비노출 검증 방식을 채택했다. [공통 테스트 기준](testing.md) · [원본 테스트 규격](https://github.com/robinjoon-homelab/kotlin-springboot-exposed-template/blob/f9fd81c77d965f4d71d26b8fd2bdc236bbd2b912/docs/development.md#테스트-범위) · [템플릿 CI](https://github.com/robinjoon-homelab/kotlin-springboot-exposed-template/actions/runs/48438122124)

## 기획과 운영 원본

- [모노레포 전환 계획](https://agent-docs.homelab.robinjoon.xyz/s/simple-k3s-herness/d/7cbdf1f7-b36e-4042-a8e1-c1dc7945a56d)에는 운영 기준, 테스트 선별, 향후 앱별 전환과 복구 조건이 있다. [테스트 제거·전환·편입 판정](https://agent-docs.homelab.robinjoon.xyz/s/simple-k3s-herness/d/620dd44c-ded4-4382-bef3-fc3c3fcc0020) · [241개 파일 목록](https://agent-docs.homelab.robinjoon.xyz/s/simple-k3s-herness/d/a0170895-6547-4539-a5f2-1a315d51f741)
- 블로그는 [앱 설계와 이전 기획](../apps/notion-blog/README.md#전환-기획), [기존 배포 워크플로](https://github.com/robinjoon-homelab/Notion-Blog/blob/638ecaa9287da3080c4554abb52ab80cc6e2ec5c/.github/workflows/ci.yml), [운영 선언](https://github.com/robinjoon-homelab/Simple-K3S-Herness/blob/203385989b2c0f308f9f390cecf79719dc2e6f2f/workloads/notion-blog/values.json)을 따른다.
- 수집 플랫폼은 Agent Docs 공간 `scrapping-platform`의 [어댑터 제품 기획](https://agent-docs.homelab.robinjoon.xyz/s/scrapping-platform/d/184aea62-32a4-4a50-9702-68d8f3232e19), [기존 배포 워크플로](https://github.com/robinjoon-homelab/scraping-platform/blob/d88e52f5da06573b2e90474807a17625081bb15a/.github/workflows/ci.yml), [운영 선언](https://github.com/robinjoon-homelab/Simple-K3S-Herness/blob/203385989b2c0f308f9f390cecf79719dc2e6f2f/workloads/scraping-platform/values.json)을 따른다.
- Agent Docs의 기획·설계·운영 문서는 [Agent Docs 공간](https://agent-docs.homelab.robinjoon.xyz/s/agent-docs)에서 확인한다. DB·GitHub OAuth·S3 환경 설정은 [하네스 운영 선언](https://github.com/robinjoon-homelab/Simple-K3S-Herness/blob/eb785a1b8ac15ae043a486017d615d9777bf554a/workloads/agent-docs/values.json)과 대조했다.
- [이전 저장소 ruleset](reference/legacy-main-master-ruleset.json)은 세 앱의 원본에서 사용한 `Build and test` 검사 설정의 보관본이다. 모노레포의 GitHub 보호 규칙은 GitHub에서 관리한다.
