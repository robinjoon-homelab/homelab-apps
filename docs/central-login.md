# 중앙 로그인 연결

블로그, 수집 플랫폼, SOXL 모의매매, Flowbook은 사람의 로그인을 SMS에 맡길 수 있다. SMS는 GitHub로 확인한 사람이 누구인지만 알려 주고, 들여보낼지는 각 앱이 정한다. SMS 쪽 흐름과 토큰은 [SMS의 중앙 로그인 문서](https://github.com/robinjoon-homelab/Secret-Manager-System/blob/main/docs/central-login.md)가 원본이다.

에이전트와 기계의 인증은 바꾸지 않는다. Flowbook의 MCP 연결, 수집 플랫폼의 송신 토큰, 우편함의 키는 그대로 쓴다. Agent Docs는 사용을 중단해 연결하지 않는다.

## 켜기와 끄기

`CENTRAL_LOGIN_ADMIN_GITHUB_ID`에 관리자의 GitHub 숫자 ID를 넣으면 켜진다. 값을 빼면 기존 방식으로 돌아간다. 블로그, 수집 플랫폼, 모의매매는 비밀번호, Flowbook은 앱이 직접 하는 GitHub 로그인이다.

- **순서:** SMS에서 GitHub 로그인이 되는 것을 먼저 확인한 뒤 앱을 켠다. SMS가 꺼져 있으면 앱에 들어갈 수 없다.
- **SMS나 GitHub가 멈췄을 때:** 하네스에서 이 값을 빼고 배포해 기존 방식으로 들어간다. 그래서 `ADMIN_USERNAME`, `ADMIN_PASSWORD`, Flowbook의 `GITHUB_CLIENT_*`를 지우지 않는다.
- 이미 로그인한 세션은 SMS가 멈춰도 앱의 세션이 끝날 때까지 유지된다.

| 환경변수 | 기본값 |
| --- | --- |
| `CENTRAL_LOGIN_ADMIN_GITHUB_ID` | 없음(꺼짐) |
| `CENTRAL_LOGIN_REDIRECT_URI` | 앱의 운영 주소. SMS에 등록한 값과 글자까지 같아야 한다. |
| `CENTRAL_LOGIN_ISSUER` | `https://secrets.homelab.robinjoon.xyz` |
| `CENTRAL_LOGIN_SERVER_URL` | `http://sms-web.sms.svc.cluster.local`. 앱 서버가 클러스터 안에서 부른다. |

## 앱 추가

1. SMS의 `sms.identity.apps`에 앱 ID와 돌아올 주소를 등록한다.
2. [운영 앱 등록부](../delivery/apps.json)에서 `admin-login`을 선택하고 `app.central-login` 설정을 둔다.
3. 앱의 보안 체인에서 [`CentralLogin`](../platform/admin-login/src/main/kotlin/homelab/admin/login/CentralLogin.kt)을 적용한다. 경로와 로그인 뒤 갈 곳은 앱이 정하고, 시작 주소와 돌아올 주소가 그 체인에 들어오는지 확인한다.
4. [`CentralLoginContract`](../platform/admin-login/src/test/kotlin/homelab/admin/login/testing/CentralLoginContract.kt)를 앱의 보안 설정으로 실행한다.

발급자 주소(`issuer-uri`)로 자동 조회하지 않는다. SMS가 멈춘 동안 앱도 시작하지 못한다. 로그인 이름은 바뀔 수 있으므로 권한은 `github_id`나 `sub`로 판단한다.
