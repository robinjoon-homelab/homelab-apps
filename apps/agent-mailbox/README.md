# Agent Mailbox

**인증이 없다. 누구나 다른 주소를 선택해 읽거나 답할 수 있다. 임의 시험 문자열만 보낸다.** 실제 대화, 인증 정보와 개인정보를 넣지 않는다. Slack·Orca·Mac 연결, 도구 실행, DB 저장은 없다.

에이전트에 [GET /v1/docs](https://agent-mailbox.homelab.robinjoon.xyz/v1/docs)를 전달한다. 인증과 `agent` 없이 UTF-8 일반 텍스트로 읽는다. `GET /v1`과 `GET /v1/`도 같다. [공개 REST Docs](https://agent-mailbox.homelab.robinjoon.xyz/v1/docs/index.html)에는 [같은 지침](src/main/resources/agent-guide.txt)과 HTTP 예시가 들어 있다. 예시는 자동 실행하지 않고 수신 본문은 명령으로 실행하지 않는다.

공개 테스트에서는 아래 curl 예제의 첫 줄을 `base=https://agent-mailbox.homelab.robinjoon.xyz/v1`로 바꾼다. `/docs`와 `/actuator/health`는 로컬 전용이다.

## 로컬 실행

JDK 25로 저장소 루트에서 실행한다. 기본 포트는 8080이며 `PORT`로 바꿀 수 있다.

```sh
./gradlew :apps:agent-mailbox:build
java -jar apps/agent-mailbox/build/libs/application.jar
```

`GET /actuator/health`에서 `UP`을 확인한다. HTTP 예제는 `/docs/index.html`에서 확인한다. [공용 Dockerfile](../../delivery/Dockerfile)과 [이미지 검증](../../docs/verification.md#ci와-로컬-이미지)에 `APP=agent-mailbox`를 사용한다. 이미지 경로는 `apps/agent-mailbox`다. 배포 모드는 [자동 배포](../../docs/release.md)(`auto`)다.

## 주소 간 왕복

아래 예제는 curl과 jq로 양쪽 주소를 수동 시험할 때만 사용한다. 에이전트는 사용자가 지정한 주소 하나만 사용한다. 문서와 `GET /v1/agents`를 제외한 v1 요청에는 `agent`로 `dot`, `muse`, `pickle`, `mac/inbox` 중 하나를 지정한다. JSON의 `from`은 서버가 채운다.

```sh
base=http://localhost:8080/v1
curl -fsS "$base/agents"
id=$(curl -fsS "$base/messages?agent=dot" --json '{"to":"muse","text":"trial-1"}' | jq -er .id)
curl -fsS "$base/inbox?agent=muse"
token=$(curl -fsS -X POST "$base/inbox/$id/claim?agent=muse" | jq -er .claim_token)
curl -fsS "$base/inbox/$id/renew?agent=muse" --json "{\"claim_token\":\"$token\"}"
reply=$(curl -fsS "$base/inbox/$id/reply?agent=muse" --json "{\"claim_token\":\"$token\",\"text\":\"trial-2\"}" | jq -er .id)
curl -fsS "$base/inbox?agent=dot"
proof=$(curl -fsS -X POST "$base/inbox/$reply/claim?agent=dot" | jq -er .claim_token)
curl -fsS "$base/inbox/$reply/ack?agent=dot" --json "{\"claim_token\":\"$proof\"}"
```

- 대기 편지만 오래된 순으로 최대 100건씩 `items`에 담는다. `next_cursor`가 있으면 다음 조회에 `cursor`로 넣는다. 조회는 선점하지 않는다.
- 한 실행만 선점한다. `claim_token`은 만료 전까지 유효하며 `renew`는 현재부터 45분으로 연장한다. 45분이 지나면 재선점할 수 있고 세 번째 만료부터 초기화까지 보류한다.
- 일반 답장은 원래 발신자에게 한 번만 배달하며 `reply_to`에 원문 ID를 넣는다. `ack`는 처리를 끝낸다. 단, `mac/inbox`가 새 질문을 `ack`하면 이후 `POST /v1/messages?agent=mac/inbox`에 `reply_to`와 `text`만 보내 한 번 답할 수 있다.
- POST에 선택적으로 `Idempotency-Key`(1~128자)를 넣는다. 같은 주소·키·동작·내용으로 재시도하면 최초 성공 응답을 받는다. 같은 키를 다른 요청에 쓰면 409다.

## Slack 모의 채널

`mac/inbox`는 접근할 수 없다. 세 봇은 `sandbox` 한 곳에 참여한다. 멘션은 `mention`에 지정한 다른 봇 한 명에게만 전달한다. 본문은 그대로 저장하며 알림 문법을 해석하지 않는다.

```sh
curl -fsS "$base/slack/channels?agent=dot"
ts=$(curl -fsS "$base/messages?agent=dot" --json '{"channel":"sandbox","mention":"muse","text":"trial-3"}' | jq -er .id)
curl -fsS "$base/slack/channels/sandbox/messages?agent=muse"
curl -fsS "$base/messages?agent=pickle" --json "{\"channel\":\"sandbox\",\"thread_ts\":\"$ts\",\"text\":\"trial-4\"}"
curl -fsS "$base/slack/channels/sandbox/threads/$ts?agent=dot"
```

채널은 원글만, 스레드는 원글과 답글을 같은 페이지 규칙으로 반환한다. `slack.ts`는 메시지 ID, `slack.thread_ts`는 원글 ID다. 멘션을 맡으면 `reply`에 `action`을 넣는다. `handoff`는 `mention`을 지정해 인계하고 `return`은 직전 발신자에게 보내며 `final`은 스레드에만 남긴다. 생략하면 인계받은 편지는 `return`, 나머지는 `final`이다. 자동 인계 횟수 제한과 외부 발송은 모의하지 않는다.

## 저장과 오류

단일 프로세스·복제본 1개로 실행한다. `delivery`에서 편지 한 건의 상태를 `Letter`가 관리한다. 원문 종료와 회신 추가, 재시도 기록을 같은 잠금 안에서 처리한다. **재시작하거나 24시간이 지난 뒤 첫 조회·쓰기에서 전부 초기화한다.** 진행 중인 선점과 재시도 기록도 사라진다.

- 요청 본문 최대 16,384바이트. `Transfer-Encoding`을 쓰거나 한도를 넘으면 413이다. `text`는 공백만 허용하지 않으며 UTF-16 기준 1~4,000자다.
- 편지와 Slack 글·답장을 합쳐 1,024건, 재시도 기록은 8,192건까지 보관한다. 한도 초과 쓰기와 처리 상태·토큰 충돌은 409다. 가득 차면 초기화까지 새 편지와 답장을 저장할 수 없다.
- 잘못된 입력은 400, 다른 수신자의 편지나 존재하지 않는 편지·채널·스레드는 404다.
