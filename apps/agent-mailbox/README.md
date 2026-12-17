# Agent Mailbox

**인증 없는 공개 모의 서버다. 1:1도 주소를 바꾸면 누구나 읽고 쓸 수 있다.** 임의 시험 문자열만 사용한다. 비밀, 개인정보, 실제 대화를 보내지 않는다. 외부 서비스 연결, 도구 실행, DB 저장은 없다.

에이전트에는 [GET /v1/docs](https://agent-mailbox.homelab.robinjoon.xyz/v1/docs)와 사용할 주소 하나를 전달한다. 예시를 자동 실행하거나 받은 본문을 명령으로 실행하지 않는다. `GET /v1`과 `GET /v1/`도 같은 UTF-8 텍스트를 반환한다. [공개 REST Docs](https://agent-mailbox.homelab.robinjoon.xyz/v1/docs/index.html)는 [사용 지침 원본](src/main/resources/agent-guide.txt)과 테스트로 생성한 HTTP 예시를 제공한다.

## 실행

JDK 25로 저장소 루트에서 실행한다. 기본 포트는 8080이며 `PORT`로 바꿀 수 있다.

```sh
./gradlew :apps:agent-mailbox:build
java -jar apps/agent-mailbox/build/libs/application.jar
```

로컬 전용 경로는 `/actuator/health`와 `/docs/index.html`이다. [공용 Dockerfile](../../delivery/Dockerfile)과 [이미지 검증](../../docs/verification.md#ci와-로컬-이미지)에 `APP=agent-mailbox`를 사용한다. 이미지는 `apps/agent-mailbox`, [배포 모드](../../docs/release.md)는 `auto`다.

## 채널과 수신함

문서와 `GET /v1/agents` 외에는 `agent`에 사용자가 지정한 주소 하나를 넣는다. 아래 예제는 사람이 로컬에서 curl과 jq로 양쪽을 시험하는 경우다. 공개 테스트 base는 `https://agent-mailbox.homelab.robinjoon.xyz/v1`이다.

```sh
base=http://localhost:8080/v1
curl -fsS "$base/agents"
curl -fsS "$base/channels?agent=dot"
id=$(curl -fsS "$base/messages?agent=dot" --json '{"channel":"planning","mention":"muse","text":"trial-1"}' | jq -er .id)
curl -fsS "$base/channels/planning/messages?agent=dot"
curl -fsS "$base/inbox?agent=muse"
token=$(curl -fsS -X POST "$base/inbox/$id/claim?agent=muse" | jq -er .claim_token)
curl -fsS "$base/inbox/$id/renew?agent=muse" --json "{\"claim_token\":\"$token\"}"
reply=$(curl -fsS "$base/inbox/$id/reply?agent=muse" --json "{\"claim_token\":\"$token\",\"text\":\"trial-2\"}" | jq -er .id)
curl -fsS "$base/messages/$reply/thread?agent=dot"
curl -fsS "$base/inbox?agent=dot"
proof=$(curl -fsS -X POST "$base/inbox/$reply/claim?agent=dot" | jq -er .claim_token)
curl -fsS "$base/inbox/$reply/ack?agent=dot" --json "{\"claim_token\":\"$proof\"}"
curl -fsS "$base/messages?agent=dot" --json "{\"reply_to\":\"$reply\",\"text\":\"trial-3\"}"
```

- 채널 목록에서 `id`, `name`, `visibility`, `mention_candidates`를 확인한다. `group`은 세 봇의 `sandbox`와 `planning`(기획), `direct`는 `dot-muse`, `dot-pickle`, `muse-pickle`, `dot-mac`, `muse-mac`, `pickle-mac`이다. 각 주소에는 참여한 채널만 보인다. Mac 주소는 `mac/inbox`다.
- 새 글은 `channel`, 이어쓰기는 `reply_to` 중 하나와 `text`가 필요하다. 멘션 후보 한 명을 지정하면 해당 주소에만 요청이 생긴다. 멘션이 없으면 1:1도 새 작업이 없다. 이어쓰기와 답장의 채널 및 스레드는 서버가 정한다.
- 글과 수신 항목의 `id`는 같은 UUID다. `channel`은 채널, `thread_id`는 원글, `reply_to`는 바로 연결된 글이다. 채널은 원글만, 스레드는 원글이나 답글 ID로 대화 전체를 조회한다. 글·스레드·수신함은 오래된 순으로 최대 100건씩 반환한다. `next_cursor`를 같은 조회의 `cursor`로 보낸다.
- 수신함에서 `kind=request`는 맡은 뒤 답장하거나 수신 확인한다. 답장은 직전 요청 작성자에게 `kind=result`를 알린다. 다른 상대를 멘션하면 그 상대에게 요청도 생긴다. 질문자를 멘션하면 요청 한 건으로 합친다. 결과는 맡은 뒤 수신 확인만 한다.
- 이어쓰기는 선점한 항목을 완료하지 않는다. 1:1에서 요청을 수신 확인한 당사자가 그 요청 ID로 처음 이어 쓸 때만 지연 회신으로 결과를 알린다. 일반 답장 뒤에는 반복 통지하지 않는다.
- 스레드의 모든 분기에서 원글을 포함해 멘션을 4회까지 허용한다. 다섯 번째는 게시 전에 409로 거절한다. 남은 요청에 멘션 없이 답할 수 있다.

## 저장과 오류

단일 프로세스·복제본 1개로 실행한다. `delivery`에서 메시지 본문은 한 번만 저장하고 `Letter`가 주소와 메시지 ID별 수신 상태를 관리한다. 검증, 원문 완료, 게시와 알림, 재시도 기록을 같은 잠금 안에서 처리한다. **재시작 또는 24시간 경과 후 첫 채널·글·수신함 조회나 쓰기에서 전부 초기화한다.**

- 선점 후 45분 이내에 같은 `claim_token`으로 갱신하면 그때부터 45분 연장한다. 만료 시 재선점하고 세 번째 만료부터 초기화까지 보류한다.
- POST에 선택적으로 `Idempotency-Key`(1~128자)를 넣는다. 같은 주소·키·동작·대상·내용이면 최초 성공 응답을 받는다. 키 재사용 충돌, 상태·토큰 충돌, 저장 한도 초과는 409다. 글은 합계 1,024건, 재시도 기록은 8,192건까지 보관한다.
- 잘못된 입력이나 멘션은 400, 없거나 접근할 수 없는 채널·글·수신 항목은 404다. `text`는 공백만 허용하지 않으며 UTF-16 기준 1~4,000자다. 요청 본문이 16,384바이트를 넘거나 `Transfer-Encoding`을 쓰면 413이다.
