# 모노레포 에이전트 지침

`git status --short`로 기존 변경을 확인하고 작업 디렉터리로 대상 앱을 선택한다. 세 앱이 같은 Git 원격을 사용한다. [이관 출처](docs/provenance.md#기획과-운영-원본)에서 앱별 Agent Docs 공간을 확인한다.

| 작업 | 첫 문서 |
| --- | --- |
| 블로그 동작·HTTP·화면·DB | [블로그 AGENTS.md](apps/notion-blog/AGENTS.md) |
| 수집 어댑터·저장·처리 이력 | [수집 플랫폼 AGENTS.md](apps/scraping-platform/AGENTS.md) |
| 문서 서버·React 화면·adocs CLI | [Agent Docs AGENTS.md](apps/agent-docs/AGENTS.md) |
| 할 일·주문·판매·재고 예제 | [예제 실행과 검증](samples/architecture/README.md) · [공통 아키텍처](docs/architecture.md) |
| 경계·역할·일관성, 코드·테스트 기준과 예외 | [공통 아키텍처](docs/architecture.md) · [코드 품질](docs/code-quality.md) · [공개 동작에 따른 테스트 범위](docs/testing.md) |
| 검사 규칙·fixture·빌드 연결 | [검사기 유지보수](docs/quality-maintenance.md) |
| CI·이미지 검증·앱 등록 | [루트 빌드](README.md#빌드) · [CI와 새 앱](docs/verification.md) · [운영 원본](docs/provenance.md) |

요청을 확인할 수 있는 완료 조건으로 바꾸고 관련 코드와 테스트를 읽는다. 결과를 바꾸는 업무 사실이 빠졌으면 질문한다. 여러 유형의 변경에는 해당 기준을 함께 적용한다. 문서만 바꾸면 연결된 원본과 경로·규격 조건을 대조한다.

[앱별 소유권과 의존 경계](docs/architecture.md)를 지킨다. 공통 도구를 고칠 때는 [버전 카탈로그](gradle/libs.versions.toml), [빌드 관례 플러그인](build-logic/src/main/kotlin), [앱별 capability](delivery/apps.json)를 확인한다.

## 작업 원칙

- 필요한 범위만 변경하고 요구에 없는 계층이나 의미 없는 추상화를 추가하지 않는다. 작업 규모를 이유로 설계·품질·검증 기준을 생략하지 않는다.
- 독립 작업은 파일 소유권을 나누어 병렬 진행한다. 같은 파일을 동시에 수정하지 않으며 가능하면 다른 에이전트가 결과를 검토한다.
- 검사 실패를 숨기려고 규칙·테스트를 약화하지 않는다. 예외는 [정해진 범위와 사유 기록](docs/code-quality.md)을 따른다.
- 커밋·푸시·PR 생성·배포·하네스 수정은 사용자가 요청한 범위에서만 실행한다. 이미 받은 권한은 다시 묻지 않는다.
- 토큰·비밀번호·`.env`·`local.env`를 커밋하거나 로그에 출력하지 않는다. 공개 범위와 자격 조건은 대상 앱의 README를 따른다.
- 문서는 행동·금지·확인 조건으로 작성한다. 부가 설명은 사용자가 요청한 항목에만 남기고 승인 절차를 임의로 추가하지 않는다.
- 규칙은 원본 문서에서 수정하고 다른 문서에서는 링크한다. 문서와 구현이 어긋나면 의도한 계약을 확인해 함께 정정한다.
- 코드 주석은 이유와 주의점을 설명한다. 소스 코드에 채팅용 화살표나 강조 형식을 넣지 않는다.

## 완료와 보고

안내 문서만 고쳤으면 루트의 `python3 delivery/ci.py check-docs`로 상대 경로를 확인하고 바뀐 제목 링크도 대조한다. 앱 동작을 바꾸면 관련 테스트를 먼저 실행하고 앱 단위 빌드를 확인한다. 예제는 `./gradlew :samples:architecture:build`, 공통 변경은 루트 `./gradlew build`로 검증한다. 자동 포맷 이후 diff까지 확인하고 실제 실행 결과를 보고한다.

최종 보고는 한국어로 짧게 작성하며 다음 증거를 남긴다.

- 바뀐 동작과 중요한 계약·제약.
- 경계·일관성 계약을 바꿨다면 선택 근거와 채택하지 않은 대안.
- 실행한 검증 명령과 결과, 실행하지 못한 검증과 이유.
- 사람이 판단해야 할 미해결 사항이 있다면 필요한 결정.
