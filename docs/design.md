# 공통 디자인 토큰

색·글자·간격·크기·상태는 [디자인 시스템 저장소](https://github.com/robinjoon-homelab/homelab-design-system)의 `systems/<id>/tokens.json`에서 바꾼다. 앱과 예제의 공통 CSS는 [등록부](../platform/design-systems/registry.json)의 `default.id`와 `default.version`으로 [homelab@0.2.0의 토큰](../platform/design-systems/homelab/0.2.0/tokens.json)을 선택한다. 토큰 파일의 `version: 1`은 JSON 형식의 버전이다.

[생성기와 별칭](../platform/design-tokens/generate.py)은 Python 표준 라이브러리만 사용한다. CSS 두 벌을 저장소에 함께 기록한다. 앱 빌드·실행 시 Python이나 다른 앱의 산출물이 필요 없고 외부로 내보낸 키트도 그대로 동작한다. API 전용 서버에는 Node나 새 클래스패스 의존성이 생기지 않는다.

## 소비 방법

여러 시스템의 배포 파일은 [가져오기 절차](../platform/design-systems/README.md)를 따른다. 앱의 공통 색상 원본, 관리자 화면에 등록하는 부품 버전, 화면 흐름 문서 전체의 테마는 따로 선택한다.

- 화면 흐름 편집기는 [버전별 카탈로그](../platform/design-systems/registry.json)에 있는 테마를 문서에서 한 번 선택한다. 각 테마에 제공하는 기본 요소와 공통 부품은 같다. [Agent Docs의 화면 흐름](../apps/agent-docs/docs/frontend-architecture.md#화면-흐름-문서)과 [에이전트용 도구](../apps/agent-docs/src/docs/asciidoc/index.adoc#flow-design)를 따른다.
- 관리자용 글 목록과 어댑터 목록은 [공용 템플릿](../platform/thymeleaf-kit/src/main/resources/templates/ui/layout.html)에 고정한 버전의 배지와 스타일을 사용한다. 이 버전을 변경할 때는 [패키징 허용 파일](../build-logic/src/main/kotlin/homelab/DesignResources.kt)도 함께 맞춘다. Agent Docs는 앱 화면에 부품을 등록하지 않는다. 화면 흐름 문서의 부품은 격리한 프레임에만 등록한다.

- 블로그·수집 플랫폼·예제는 [키트의 tokens.css](../platform/thymeleaf-kit/src/main/resources/static/ui/tokens.css)를 기존 [uiResources 구성](../platform/thymeleaf-kit/build.gradle.kts)과 [Thymeleaf 관례](../build-logic/src/main/kotlin/homelab.thymeleaf.gradle.kts)로 받는다. 앱에 복사하거나 CSS에서 `@import`하지 않는다. 제목·본문 색은 `--ui-text`, 기본 면은 `--ui-surface`, 보조 영역은 `--ui-bg`다. 글꼴은 `--ui-font-sans`, `--ui-font-mono`, `--ui-font-serif`로 참조한다. [Notion 표현 자산](../apps/notion-blog/docs/frontend.md#표현-자산)의 기존 버전을 수정하지 않는다.
- Agent Docs는 [global.css](../apps/agent-docs/frontend/src/adapters/inbound/ui/styles/global.css)에서 같은 디렉터리의 [tokens.css](../apps/agent-docs/frontend/src/adapters/inbound/ui/styles/tokens.css)를 한 번 불러온다. `--bg`, `--text`, `--text-muted`, `--link`, `--focus`, `--danger` 등 기존 이름으로 접근한다. 글꼴, 보관 상태와 화면 흐름 전용 색은 앱이 소유한다. [개발 서버와 운영 빌드](../apps/agent-docs/docs/frontend-architecture.md#명령)는 같은 CSS를 읽는다.
- Flowbook의 웹은 [global.css](../apps/flowbook/frontend/src/adapters/inbound/ui/styles/global.css)에서 키트의 `tokens.css`를 [Vite 별칭](../apps/flowbook/frontend/vite.config.ts)으로 직접 읽는다. 사본이 없어 생성기에 출력 경로를 더하지 않는다. `--ui-*` 이름으로 접근한다.
- 색은 `light-dark()`로 현재 `color-scheme`을 따른다. 키트의 시스템 설정과 React의 시스템 설정·명시적 `data-theme` 선택을 지킨다. 공통 값은 `--hl-*`로 참조하고 앱에서 재정의하지 않는다. 전용 화면의 상태·마크업·동작은 앱에 둔다. 외부 글꼴이나 CDN을 추가하지 않는다.

## 앱별 적용과 확인

- [블로그](../apps/notion-blog/docs/frontend.md#공개-페이지-예외)에서는 사용자 머리글, 첫 글의 실제 표지, 표지 없는 목록, 태그와 검색어 해제의 조합을 확인한다. [표시 조건](../apps/notion-blog/docs/ddd-architecture.md#홈과-카테고리)에 맞춰 사이트 삽화와 글 표지를 구분한다.
- [수집 플랫폼](../apps/scraping-platform/docs/frontend.md#최근-요청)에서는 접수와 저장 결과, 요약 행과 전체 열, 상세 복귀 후 선택한 조건과 초점을 확인한다.
- [Agent Docs](../apps/agent-docs/docs/frontend-architecture.md#화면과-입력-복구)에서는 저장 실패 후 재시도, 권한 변경 시 입력 복구, 충돌 선택과 댓글 복귀를 확인한다.
- [SOXL 모의매매](../apps/toss-trading/README.md)에서는 키 등록 전과 운용 중, 보유 중 정지 및 매도 대기 상태에서 잔고·한도·다음 확인 시각과 조작 가능 여부를 확인한다.
- Thymeleaf 앱과 [예제](../samples/architecture/README.md#검증)는 [공용 상단 탐색](../platform/thymeleaf-kit/src/main/resources/templates/ui/layout.html)을 사용한다. Tab으로 첫 링크를 열고 Enter로 본문에 진입한 뒤 다음 Tab이 본문 조작 요소로 이동하는지 확인한다.

## 역할과 조합

색 배열은 밝은 값, 어두운 값, 쓰임 순이다. 두 모드 각각에서 상대 휘도로 계산한 대비가 기준 이상이어야 한다. 반올림 전 값을 비교한다.

- 본문 `ink`, 설명 `muted`, 동작 `action`, 상태 `ok`·`warn`·`danger`·`agent`를 `paper`·`surface`·`wash`에 올릴 때 최소 4.5∶1을 유지한다. 강조 버튼은 `on-action`을 `action` 위에 쓴다. 선택 여부에는 밑줄·테두리·위치 중 하나를 추가한다.
- 완료·주의·실패·에이전트 변경은 각각의 `-bg` 위에 해당 상태 글자와 `ink`·`muted`·`action`을 쓴다. 댓글의 `mark`·`mark-active`에는 `ink`를 쓴다. 이 조합도 최소 4.5∶1이다. 상태는 글자와 기호로도 구별한다. 해결이 필요한 실패는 원인과 복구 동작을 함께 남긴다.
- 입력 경계 `edge`와 포커스 `focus`는 기본·보조·선택 배경과 네 상태 배경에서 최소 3∶1을 유지한다. `--ui-edge`·`--border-strong`을 입력에 쓰고, `--ui-line`·`--border`는 장식에만 쓴다. 포커스 선은 `--hl-focus-width` 2px, 간격은 `--hl-focus-offset` 3px이다.
- 간격은 `--hl-space-4`부터 `--hl-space-64`까지 원본에 있는 4px 단위 중 고른다. 모서리는 `--hl-radius-control` 6px, `--hl-radius-group` 10px이다. 조작 최소 크기는 `--hl-compact-min` 32px, 주요 터치 동작은 `--hl-touch-min` 44px이다. 상태 전환에는 `--hl-state-ms` 140ms를 쓰고 동작 줄이기 설정을 존중한다.

## 한글 조판

`type` 배열은 기준 크기와 줄 높이(px), 굵기, 쓰임 순이다. `feature`, `heading`, `section`, `reading`, `editor`, `ui`, `label`, `mono`에서 역할을 골라 `--hl-<역할>-size`(rem), `-leading`(배율), `-weight`를 함께 쓴다. 브라우저 기본 글자 크기를 고정하지 않는다.

- 짧은 제목은 `word-break: var(--hl-title-break)`로 어절을 우선한다. 산문은 `--hl-prose-break`와 `line-break: var(--hl-prose-line-break)`를 사용한다. 긴 ID는 `overflow-wrap: var(--hl-overflow-wrap)`으로 셀 안에서 나눈다. 표와 정렬이 필요한 코드는 해당 영역만 가로로 스크롤한다. 원문에 화면용 개행을 넣지 않는다.
- 블로그 일반 산문은 17px/30px다. 폭은 `--hl-measure-blog-fallback`(680px)을 기본으로 두고 `@supports (width: 1ic)` 안에서 `--hl-measure-blog`(40ic)를 사용한다.
- 화면 전환 기준은 문서 탐색 1024px, 넓은 표 1040px다. CSS 변수는 미디어 쿼리 조건에서 해석되지 않으므로 조건 숫자는 원본 `measure`와 대조한다.

## 변경과 검증

공통 토큰을 바꿀 때는 [기본값 전환](../platform/design-systems/README.md#기본값-전환) 절차를 따른다. 추가 등록만 하면 기존 CSS는 유지된다. 가져온 토큰과 생성 CSS는 직접 수정하지 않는다. 기존 앱에서 쓰는 역할을 바꾸면 생성기의 별칭과 소비자도 함께 확인한다.

기본값을 전환해도 화면 부품의 번들 버전은 바뀌지 않는다. 부품도 교체할 때는 [소비 방법](#소비-방법)의 공용 템플릿에 고정한 경로와 패키징 허용 파일을 함께 확인한다.

저장소 루트에서 Python 3.10 이상으로 다음 명령을 실행한다. 등록부·배포 파일·생성 CSS와 [키트 매니페스트](../platform/thymeleaf-kit/config/ui/kit.sha256)를 함께 커밋한다.

```sh
python3 platform/design-tokens/generate.py --write
python3 platform/thymeleaf-kit/scripts/sync-ui-kit.py --write-manifest
python3 platform/design-tokens/generate.py --check
python3 -m unittest discover -s delivery/tests
```

[CI](../.github/workflows/ci.yml)의 저장소 검사에서 [토큰 검증](../delivery/tests/test_design_tokens.py)을 실행한다. 기본 ID와 버전에 일치하는 항목은 정확히 하나여야 한다. 생성물 누락·불일치, React import 누락·별칭 덮어쓰기, 필수 역할 누락·중복, 범위 위반, 대비 미달, 키트 반출 실패를 확인한다. 소비자 CSS가 정의된 공통 역할을 참조하는지, 수집 화면이 동작 색을 덮어쓰지 않는지도 확인한다. `--check`는 파일을 고치지 않는다.

[키트 변경 절차](quality-maintenance.md#ui-검사기)에 따라 반출을 검증하고 [앱별 빌드](../README.md#빌드)와 [예제 검증](../samples/architecture/README.md#검증)을 실행한다. 화면에 적용할 때는 두 모드의 실제 글자와 배경 조합, 키보드 초점, 긴 한글·ID, 좁은 화면과 확대 상태를 따로 확인한다.
