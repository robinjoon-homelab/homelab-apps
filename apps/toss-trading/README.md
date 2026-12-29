# SOXL 모의매매

미국 정규장의 SOXX 가격을 보고 SOXL 매수·매도를 모의 체결한다. 한 명의 운영자가 가상 원금 1,000달러로 사용한다. 실제 계좌 조회, 주문, 환전 경로는 없다. 기본 상태는 정지다.

[SOXL 모의매매](https://toss-trading.homelab.robinjoon.xyz/)의 [배포 모드](deploy/release-mode)는 `auto`다. `main`에 반영한 앱 변경을 CI가 검증한 뒤 기존 워크로드의 이미지 태그를 갱신한다. 자동 배포는 모의매매를 시작하지 않는다.

## 첫 배포

워크로드가 없을 때만 아래 절차를 사용한다. 기존 워크로드에 초기 생성 요청을 반복하지 않는다.

1. [공통 첫 배포 절차](../../docs/release.md#main-병합과-첫-배포)에 따라 `toss-trading`의 초기 이미지를 게시하고 검증한 태그를 사용한다. 초기 게시에는 `bootstrap` 모드를 사용한다. 운영 이미지와 기동 상태를 확인한 뒤 `auto`로 전환한다.
2. 아래 명령으로 [초기 설정](deploy/bootstrap.json)을 배포 요청 본문으로 변환한다. `IMAGE_TAG`에는 검증한 불변 태그만 넣는다. 이 명령은 출력만 한다. 실제 생성은 [배포 요청 API](https://deploy.homelab.robinjoon.xyz/)의 `POST /v1/apps/toss-trading`으로 진행한다.
3. 하네스가 `toss-trading` 네임스페이스와 논리 DB `toss_trading`을 만들고 공용 DB 접속 설정을 제공한다. 네임스페이스가 생기면 [SMS](https://secrets.homelab.robinjoon.xyz)에서 아래 실행용 Secret을 등록한다. 등록 전까지 컨테이너는 시작하지 않는다.
4. Argo CD에서 동기화·상태·이미지 digest를 확인한 뒤 HTTPS `/actuator/health/readiness`가 200인지 확인한다. `https://toss-trading.homelab.robinjoon.xyz/`에서 로그인하고 API 키를 등록한다. 모의매매를 시작해야 시세를 주기적으로 확인한다.

```sh
APP_NAME=toss-trading REGISTRY_HOST=registry.homelab.robinjoon.xyz \
REGISTRY_IMAGE=apps/toss-trading IMAGE_TAG="${IMAGE_TAG:?검증한 초기 이미지 태그 필요}" \
python3 delivery/deploy.py plan
```

### SMS에 등록할 값

`toss-trading` 네임스페이스에 Kubernetes `Opaque` Secret `toss-trading-runtime`을 하나 만든다. CI용 자격과 구분한다.

| 키 | 값 |
| --- | --- |
| `username` | 개인용 운영자 로그인 아이디 |
| `password` | `{bcrypt}` 접두사를 붙인 운영자 비밀번호 해시 |
| `encryption-key` | 최초 1회 무작위로 만든 32바이트를 표준 Base64로 인코딩한 44자. 패딩을 포함하고 줄바꿈을 제외한다. |

Mac에서는 아래 명령을 한 줄씩 실행한 뒤 각각 해당 칸에 붙여 넣는다. 첫 줄에서 정한 원래 비밀번호로 로그인한다. 암호화 키는 비밀번호 관리자에 별도로 보관한다. 매 배포마다 새로 생성하면 기존 API 키를 읽지 못한다.

```sh
htpasswd -nBC 12 operator | sed 's/^[^:]*:/{bcrypt}/' | tr -d '\n' | pbcopy
openssl rand -base64 32 | tr -d '\n' | pbcopy
```

[중앙 로그인](../../docs/central-login.md)을 켜면 관리자 비밀번호 대신 SMS로 로그인한다. 켜거나 끄면 앱이 재시작되므로 미국 정규장이 닫힌 시간에 바꾼다.

Secret 변경은 실행 중인 프로세스에 자동 적용되지 않는다. 교체 전 모의매매를 정지한다. 암호화 키를 바꿨을 때에는 새 설정으로 재기동한 뒤 웹에서 토스 키를 다시 등록한다.

### 토스증권 연결

- [WTS 설정의 Open API 허용 IP](https://developers.tossinvest.com/docs/auth)에 홈랩 외부 통신 프록시가 사용하는 공인 IP를 등록한다. 주소가 바뀌면 다시 등록한다. 중앙 프록시의 TLS 검사 대상이므로 해당 프록시도 신뢰할 수 있어야 한다.
- Client ID와 Client Secret은 로그인 뒤 설정에 함께 입력한다. [클라이언트당 유효 토큰은 하나](https://openapi.tossinvest.com/openapi-docs/faq.md)다. 다른 프로그램과 같은 키를 쓰면 서로 인증이 끊길 수 있다. 키 교체 중 새 토큰이 발급되면 기존 토큰도 만료될 수 있다.
- 앱은 [토스증권 API](https://openapi.tossinvest.com/openapi-docs/latest/openapi.json) 중 토큰 발급과 미국 시장 일정·분봉·호가 조회만 허용한다. 키를 저장하기 전에 SOXX 분봉과 SOXL 호가 조회를 확인한다. 저장된 키 쌍은 AES-256-GCM으로 암호화하고 화면에 다시 노출하지 않는다. 원본 시세와 기록은 개인용으로만 사용한다.

## 매매와 장애 처리

- 개장 15분 뒤에 SOXX 시가가 직전 정규장 마지막 5분봉 종가보다 1% 이상 높고 첫 15분봉 종가가 시가를 넘으면 SOXL을 하루 한 번 매수 시도한다. 1분 안에 판단하지 못하면 건너뛴다. 분봉은 종료 시각을 사용하며 미국 동부 거래일에 맞춘다.
- 수수료를 포함한 한도는 0.01~300.00달러다. 가용 현금과 한도 이내의 최대 정수 수량을 매도 1호가에 산다. SOXL 5분봉 종가가 매수가의 96% 이하이거나 폐장 15분 전이면 매수 1호가에 전량 매도 시도한다. 조기 폐장도 거래 일정에 맞춘다.
- 호가가 10초보다 오래되거나 판단 전 가격이면 체결하지 않는다. 양쪽 호가, 정상적인 가격 순서와 충분한 최우선 잔량이 필요하다. 부분 체결은 가정하지 않는다. 미국 일부 거래소의 호가이므로 실제 체결 가격·물량은 달라질 수 있다.
- 응답 누락 시 진행 중인 구간을 종가로 채우지 않는다. 오래 누락된 구간은 판단을 놓칠 수 있다. 다음 완성 봉부터 판단을 이어가고 장 마감 청산은 별도로 시도한다. 손절가는 손실 상한을 보장하지 않는다.
- 매도 미체결 시 장중 30초 후 다시 확인하고, 마감 후에는 다음 정규장으로 이월한다. 이월분을 매도한 날에는 새로 매수하지 않는다. 분할·병합·배당과 실제 계좌별 세금·할인 혜택은 모형에서 제외한다.
- [해외주식 수수료와 제비용](https://corp.tossinvest.com/ko/business?tab=commission)을 기준으로 10달러 초과 체결액에 매수·매도 각각 0.1%를 적용해 센트 미만을 버린다. 매도 시 SEC 비용 0.00206%를 센트로 반올림하고 최소 0.01달러를 적용한다. 요율 변경 시 모형과 테스트를 함께 점검한다.
- 정지는 손절을 포함한 모든 매매를 멈추며 보유분을 자동 청산하지 않는다. 로그아웃과 서버 재시작은 운용 상태를 바꾸지 않는다. 재개 시 미확인 5분봉을 검토하고 현재 호가만 사용한다.
- 서버 한 개로 운용한다. DB에서 5초 간격으로 확인 시각이 된 계좌만 가져온다. 처리 중단 시 35초 후 재개할 수 있다. 계좌 상태와 판단 이력은 같은 트랜잭션에 저장한다. 화면에는 최신 100건이 나온다. [관리 요청과 사용법](src/docs/asciidoc/index.adoc)은 로그인 후 `/docs/index.html`에서도 읽을 수 있다.

## 로컬 검증

JDK 25를 사용해 저장소 루트에서 `./gradlew :apps:toss-trading:build`를 실행한다. 임시 PostgreSQL 17과 로컬 모의 HTTP 응답을 쓰므로 토스 키는 필요 없다. [이미지 검사](../../docs/verification.md#ci와-로컬-이미지)의 앱 ID는 `toss-trading`이다.

직접 실행할 때는 별도 테스트 DB의 `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`와 `ADMIN_USERNAME`, `ADMIN_PASSWORD`, `TRADING_ENCRYPTION_KEY`를 프로세스 환경에 전달한다. 저장소·터미널 이력·로그에 실제 값을 남기지 않는다. 기본 포트는 8080이다. 로컬에서는 `SERVER_ADDRESS=127.0.0.1 PORT=8091 ./gradlew :apps:toss-trading:bootRun`으로 실행한다.
