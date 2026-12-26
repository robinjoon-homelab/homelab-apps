# 배포 작업 지침

[모노레포 배포와 롤백](../../../docs/release.md)과 [CI와 이미지 검증](../../../docs/verification.md)을 따른다. [앱 등록](../../../delivery/apps.json)은 `apps/agent-docs` 이미지와 Eclipse Temurin `25.0.5.1_2`를 지정한다. [배포 모드](../deploy/release-mode)는 `auto`다.

## 컨테이너와 DB 계약

V37 배포 전 [에이전트 계정 이관과 구버전 호환 조건](ddd-architecture.md#업무-규칙)을 확인한다.

- 공용 [Dockerfile](../../../delivery/Dockerfile)은 `apps/agent-docs/build/libs/application.jar`를 Linux amd64 이미지로 만든다. 포트는 8080이고 UID/GID는 10001이다. [런타임 신뢰 검증](../../../delivery/security/README.md)을 적용한다.
- `prod`는 PostgreSQL `agent_docs`를 사용한다. 접속 값은 `shared-db-app` Secret에서 가져온다. 앱과 namespace 이름은 `agent-docs`, 공개 주소는 `https://agent-docs.homelab.robinjoon.xyz`다.
- GitHub OAuth 설정은 `agent-docs-runtime` Secret의 `GITHUB_CLIENT_ID`·`GITHUB_CLIENT_SECRET`에서 읽는다. 첨부는 `storage-system`의 JuiceFS S3 Gateway에 있는 `agent-docs` 버킷에 저장한다. Reflector가 앱 namespace로 복제한 `juicefs-gateway-auth`의 `access-key`·`secret-key`를 쓴다.
- [최초 워크로드 설정](../deploy/bootstrap.json)은 기존 DB·도메인·Secret 참조와 S3 설정을 기록한다. 자동 배포는 기존 하네스의 이미지 태그만 갱신한다.
- `prod`의 내부 관리 포트 `9091`에서는 Alloy의 `GET /actuator/prometheus`만 인증 없이 허용한다. 이 포트를 Ingress에 연결하지 않는다.
- 운영 지표는 소유자로 로그인한 브라우저에서 `/actuator/metrics`로 확인한다. `agentdocs.writes`는 활동 종류·행위자별 쓰기 수, `agentdocs.mcp.calls`는 도구·결과별 호출 수와 시간, `http.server.requests`는 REST 응답 시간과 상태 코드다. MCP의 `conflict`는 충돌 거절을 뜻한다.

## 배포 확인

[공통 운영 반영 확인](../../../docs/release.md#운영-반영-확인)에서 `APP=agent-docs`를 사용한다. [공개 주소](https://agent-docs.homelab.robinjoon.xyz)와 `/actuator/health`를 확인하고 기존 운영 계정 로그인, 화면 흐름 문서 조회, S3 첨부 조회를 점검한다.

## 비상 로그인 복구

- 현재 `AGENT_DOCS_OWNER`가 GitHub으로 한 번 이상 로그인해 DB에 등록되어 있어야 한다. 초기 설치 신원이나 GitHub ID를 만들지 않는다.
- 서버 컨테이너 안에서 기존 DB·소유자·공개 주소 환경을 그대로 사용해 다음 명령을 실행한다. 별도 `emergency-console` 프로필은 웹 서버·보안 설정을 로드하지 않는다. 운영 PostgreSQL에서는 `SPRING_PROFILES_ACTIVE=prod`를 유지한다.

```sh
# 현재 실행 중인 앱 파드 이름을 지정한다.
POD=실제_앱_파드_이름
kubectl -n agent-docs exec -i "$POD" -- sh -s -- /app/data/emergency-link.txt < apps/agent-docs/scripts/emergency-login.sh
```

- `/app/data/emergency-link.txt`는 존재하지 않아야 하며 모드 `0600`으로 새로 만든다. 파드의 앱 컨테이너가 여러 개면 `-c`로 대상 컨테이너도 지정한다. 파일은 운영자만 읽고 링크를 안전하게 전달한다. 링크를 앱 로그·일반 stdout·공유 터미널 기록에 복사하지 않는다.
- 링크는 발급부터 10분이며 POST 확인 때 한 번 소비한다. GET 확인 화면·링크 스캐너는 소비하지 않는다. 발급과 소비마다 현재 소유자를 확인하고 해시만 DB에 저장한다. 로그인은 기존 쿠키와 30일 idle 세션을 사용한다.
- 일반 REST·MCP에서 발급하지 않는다. 출력 실패 후 재발급할 때도 이미 발급된 허가는 10분 만료까지 남을 수 있다. 운영 링크·QA 기록·로그·스크린샷·증거를 임의 삭제하지 않는다.
