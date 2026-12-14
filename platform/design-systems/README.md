# 디자인 시스템 가져오기

[디자인 시스템 저장소](https://github.com/robinjoon-homelab/homelab-design-system)에서 시스템별로 배포한 `.tgz`와 해당 배포의 SHA-256을 준비한다. 저장소 루트에서 Python 3.10 이상으로 실행한다. `PACKAGE`는 로컬 파일 경로, `SHA256`은 공급자가 제시한 64자리 해시다.

```sh
python3 platform/design-systems/sync.py --package "$PACKAGE" --sha256 "$SHA256"
python3 platform/design-systems/sync.py --check
python3 -m unittest discover -s delivery/tests -p 'test_design_systems.py'
```

- [가져오기 도구](sync.py)는 패키지 해시와 이름·버전, 카탈로그, 배포 파일별 해시를 검증한다. `package/dist/`의 파일만 `<id>/<version>/`에 두고 [등록부](registry.json)에 추가한다. 등록부의 `sha256`은 `release.json`의 해시다.
- 같은 ID·버전으로 같은 배포 파일을 다시 가져오면 그대로 둔다. 내용이 달라지면 실패한다. 수정은 공급 저장소에서 새 버전으로 배포한 뒤 명령을 다시 실행한다. 기존 문서가 참조하는 이전 버전은 보존한다.
- Agent Docs는 등록한 시스템과 버전을 함께 사용한다. 새 항목을 추가해도 기존 문서의 선택과 앱 공통 스타일은 유지한다. 빌드나 실행 중에 공급 저장소에서 자동으로 갱신하지 않는다.
- `--check`는 네트워크나 파일 변경 없이 등록부와 모든 버전을 대조한다. 중복 키·경로, 링크, 누락·미등록 파일, 해시 불일치, 없는 기본 버전을 거부한다. [CI의 저장소 검사](../../delivery/tests/test_design_systems.py)에서도 실행한다.

## 문서 테마 선택

웹·CLI·MCP에서 본문 없이 만드는 v4 문서는 등록부의 `documentTheme`을 사용한다. `themeContract` 1의 기본 요소 16종, 공통 부품 11종과 속성 명세가 일치해야 한다. 편집 가능한 배포본끼리는 `primitives` 10종의 이름과 `shape.shapes` 6종, `sizing`의 `hug`, `fill`, `fixed`, `percent` 순서까지 같아야 한다. 이전 개별 버전은 기존 문서를 다시 그리는 데 사용한다. 이전 테마에서 편집용 테마로 넘어갈 때는 화면 요소의 `props`에 `optional: true`인 속성만 추가할 수 있다. 편집용 테마끼리는 선택 속성의 명세와 선택지까지 같아야 한다. 문서용 기본값은 다음 명령으로만 바꾼다.

```sh
python3 platform/design-systems/sync.py --package "$PACKAGE" --sha256 "$SHA256" --document-theme
python3 platform/design-systems/sync.py --check
```

등록된 버전이 있어도 문서 테마 명세가 없으면 새 문서의 기본값으로 선택할 수 없다. 이 명령은 이미 저장한 문서나 운영 앱의 스타일을 변경하지 않는다.

## 기본값 전환

첫 등록이 기본값이 된다. 이후 기본값을 바꾸거나 되돌릴 때는 원하는 버전의 패키지로 다음 명령을 명시적으로 다시 실행한다.

```sh
python3 platform/design-systems/sync.py --package "$PACKAGE" --sha256 "$SHA256" --default
python3 platform/design-systems/sync.py --check
```

기본값을 바꾸면 블로그·수집 플랫폼·Agent Docs와 예제의 공통 토큰이 달라질 수 있다. [토큰 생성과 검증](../../docs/design.md#변경과-검증)을 실행하고 등록부, 추가된 배포 파일과 생성물의 변경을 함께 확인한다.
