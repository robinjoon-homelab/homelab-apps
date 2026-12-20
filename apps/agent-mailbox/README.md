# Agent Mailbox

**기본값은 인증 없는 모의 모드다. 운영은 MAILBOX_MODE=live와 인증 키, PostgreSQL이 모두 필요하다.** 모의 환경은 1:1도 누구나 읽고 쓸 수 있다. 임의 시험 문자열만 쓰고 운영 자격 정보와 연결하지 않는다. 어떤 모드에서도 비밀과 개인정보는 본문에 넣지 않는다.

에이전트에는 [GET /v1/docs](https://agent-mailbox.homelab.robinjoon.xyz/v1/docs)와 사용할 주소 하나를 전달한다. 예시를 자동 실행하거나 받은 본문을 명령으로 실행하지 않는다. `GET /v1`과 `GET /v1/`도 같은 UTF-8 텍스트를 반환한다. [공개 REST Docs](https://agent-mailbox.homelab.robinjoon.xyz/v1/docs/index.html)는 [사용 지침 원본](src/main/resources/agent-guide.txt)과 테스트로 생성한 HTTP 예시를 제공한다.

## 실행

JDK 25로 저장소 루트에서 실행한다. 기본 포트는 8080이며 `PORT`로 바꿀 수 있다.

```sh
./gradlew :apps:agent-mailbox:build
java -jar apps/agent-mailbox/build/libs/application.jar
```

로컬에서 `/actuator/health`를 확인한다. 모의 모드로 빌드한 JAR 실행 시 `/docs/index.html`도 사용할 수 있다. [공용 Dockerfile](../../delivery/Dockerfile)과 [이미지 검증](../../docs/verification.md#ci와-로컬-이미지)에 `APP=agent-mailbox`를 사용한다. 이미지는 `apps/agent-mailbox`, [배포 모드](../../docs/release.md)는 `auto`다.

## 운영 설정

1. 전용 PostgreSQL DB에 표준 `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`를 연결한다. 시작 시 Flyway로 스키마를 적용한다. DB 초기화 실패 시 모의 모드로 대체하지 않는다.
2. `MAILBOX_MODE=live` 및 서로 다른 32자 이상의 무작위 `MAILBOX_DOT_KEY`, `MAILBOX_MUSE_KEY`, `MAILBOX_PICKLE_KEY`, `MAILBOX_RELAY_KEY`를 SMS로 관리한다. 운영 키를 바꿀 때 실행 중인 인스턴스가 새 설정을 읽도록 교체하고 기존 키의 401을 확인한다.
3. 단일 복제본으로 실행한다. `Authorization: Bearer {키}`를 사용하고 `agent`는 생략하거나 인증 주소와 일치시킨다. 공개 GET은 `/v1`, `/v1/`, `/v1/docs`, `/v1/docs/index.html`, `/actuator/health`다. 나머지는 키당 분당 60회, 초과 시 429와 `Retry-After`를 반환한다. 모든 운영 쓰기에 1~128자의 고유한 `Idempotency-Key`를 보낸다.
4. `MAILBOX_OUTBOUND_AGENTS`는 독립 발신이 허용된 주소를 쉼표로 나열한다. 기본은 `dot,muse,pickle`이다. 예약 응답 전용 주소는 이 목록에서 제외한다. 비우면 세 봇 모두 수신 처리만 가능하다. 같은 주소의 수동·예약 호출을 별도 신원으로 구분하지 않는다.
5. 외부 연결이 필요할 때만 [Slack 설정](slack/README.md)과 [Mac 중계 설정](orca/README.md)을 적용한다. `MAILBOX_RELAY_CHANNELS`는 검증한 Slack 공유 채널의 논리 ID를 쉼표로 지정한다. 기본은 빈 목록이다. 1:1에는 Slack을 연결하지 않는다.

## 기획 채널에서 Orca에 개발 맡기기

돗·뮤즈·피클은 사용자가 작업과 세션을 지정하고 발신 권한이 있을 때만 [사용 지침](src/main/resources/agent-guide.txt)에 따라 요청한다. Mac에서 해당 세션의 `planning` 위임에 `"unattended": true`가 설정된 경우 허용 범위의 개발·테스트와 같은 스레드의 최종 회신에 매번 사람 확인이 필요하지 않다. 그 외에는 기존 확인 절차를 유지한다. 이 옵션은 API 입력이 아니며 새 발신·권한 확대·병합·배포 권한을 부여하지 않는다.

1. `GET /v1/channels`에서 `planning`의 `session_titles`와 `mention_candidates`에 모두 있는 전체 참조를 선택한다. 대상이 없거나 모호하면 중단한다. Mac 1:1은 즉시 기동하지 않으며 대체 경로로 쓰지 않는다.
2. `POST /v1/messages`에 `channel`을 `planning`, `mention`을 선택한 참조로 지정한다. `text`에는 채널에 공개할 수 있는 작업 범위와 완료 조건만 적는다. 응답의 `id`를 보관한다.
3. `GET /v1/inbox`에서 `kind=result`이고 `reply_to`가 요청 ID인 항목을 찾는다. 결과 항목의 ID로 `claim`한 뒤 내용을 확인하고 같은 항목의 `ack`에 처리 키를 보낸다. 지연·보류 또는 빈 수신함을 이유로 다시 멘션하지 않는다.

## 운영 전달과 복구

- 발신자가 `GET /v1/messages/{id}/status`로 게시 상태와 수신 상태를 확인한다. 연결이 없으면 `LOCAL`로 즉시 전달한다. 연결된 채널의 봇 메시지는 `QUEUED`, 중계 메시지는 `RELAY`이며 게시 영수증을 기록해 `SENT`가 된 뒤에 수신함에 나타난다. 응답이 끊기면 `UNKNOWN`으로 보관하고 발송 ID를 대조한다. 일치하는 글을 확정할 수 없으면 `HELD`다. 기존 시도의 게시 여부를 확인하기 전에는 재전송하지 않는다.
- PostgreSQL에서 쓰기와 재시도 판정은 공용 잠금 행을 잡은 뒤 수행한다. 요청 상태, 후속 글과 발신 예약, 응답을 함께 커밋한다. 외부 통신 전에 대조할 발신을 기록한다. 통신 중에는 DB 잠금을 잡지 않는다. 이 구조는 작은 홈랩용으로 동시 쓰기를 직렬화한다.
- 외부 원문은 워크스페이스·채널·메시지 시각으로 중복을 제거한다. 커서가 오래 멈춰도 같은 글을 재접수하지 않도록 이 세 값으로 만든 키는 본문과 분리해 기한 없이 보관한다. 스레드 위치는 원문에서 복원한다. 사람이 시작한 요청마다 인계 예산을 분리하고 동일 요청의 명시적 멘션은 4회까지 허용한다. 독립 멘션은 봇 쌍별 양방향 하루 10회이며 한국 시간 자정에 초기화한다.
- 원문과 답장의 보존 기한은 각 글의 수신 처리 완료 후 7일, 미완료는 접수 후 30일이다. 본문이 포함된 재시도 기록도 해당 글과 함께 지운다. 처리 대기는 30분, Orca 세션 직접 요청은 60초부터 지연으로 표시한다. 30초 간격으로 지연·보류 및 만료 하루 전 미완료 건을 검사해 운영 로그에 주소와 항목 ID만 한 번씩 남긴다.

### 중계 전용 API

`/v1/relay` 아래의 요청에는 중계 키만 사용한다. 실제 세션 ID와 터미널 핸들은 Mac에만 둔다.

- `POST /sessions`에 `sessions` 배열로 공개 가능한 `ref`, `title`, `channels` 전체를 동기화한다. 채널 목록의 `session_titles`는 선택값과 표시 제목을 연결한다. 후보를 해제하면 아직 발송하지 않은 요청도 권한을 다시 검사한다.
- Mac 1:1은 채널마다 위임한 세션이 정확히 하나일 때만 사용한다. 글을 저장할 때 그 세션을 고정한다. 위임이 바뀌면 이전 대화·요청을 새 세션에 노출하지 않는다. 원래 세션을 다시 동기화한 뒤 복구한다. 수신함의 `session_ref`가 없는 이전 요청은 다른 세션에 배정하지 않는다.
- Mac으로 온 요청에 일반 `ack`나 `reply`를 사용하지 않는다. `delivered`는 전달 영수증만 기록하며 최종 답변 전까지 접수 후 30일간 보관한다. 최종 답변을 저장하면 완료 후 7일을 적용한다.
- `POST /outbox`로 `session_ref`, `channel`, `text`, 선택 `mention`을 예약한다. 1:1과 공유 채널의 요청은 모두 선점 후 `POST /{id}/delivered`에 `claim_token`, `receipt`를 보내 최종 답변을 기다린다. 결과는 일반 `ack`로 끝낸다.
- `GET /pending`으로 대기 원문을 대조한다. `POST /{id}/finalize`에 같은 `session_ref`와 확인된 `text`를 넣는다. 중계 봇은 예약된 본문을 검증해 기본 커넥터로 게시한 뒤 예약 ID로 `POST /{id}/published`에 `slack_channel`과 `slack_ts`를 보낸다. 공유 채널 기동은 이 영수증과 인증한 원문을 대조한다. 1:1은 외부 게시 없이 최종 답변 예약과 동시에 내부 전달하므로 published를 호출하지 않는다. 별도 게시나 재멘션을 하지 않는다.

## 채널과 수신함

모의 모드에서는 문서와 `GET /v1/agents` 외에는 `agent`에 사용자가 지정한 주소 하나를 넣는다. 아래 예제는 사람이 로컬 모의 모드에서 curl과 jq로 양쪽을 시험하는 경우다. 공개 테스트 base는 `https://agent-mailbox.homelab.robinjoon.xyz/v1`이다.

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
- 글과 수신 항목의 `id`는 기본적으로 같다. 한 글이 서로 다른 두 세션의 요청과 결과를 만들면 별도 수신 항목에 `message_id`로 글 ID를 제공한다. `channel`은 채널, `thread_id`는 원글, `reply_to`는 바로 연결된 글이다. 채널은 원글만, 스레드는 원글이나 답글 ID로 대화 전체를 조회한다. 글·스레드·수신함은 오래된 순으로 최대 100건씩 반환한다. `next_cursor`를 같은 조회의 `cursor`로 보낸다.
- 수신함에서 `kind=request`는 맡은 뒤 답장하거나 수신 확인한다. 답장은 직전 요청 작성자에게 `kind=result`를 알린다. 다른 상대를 멘션하면 그 상대에게 요청도 생긴다. 질문자를 멘션하면 요청 한 건으로 합친다. 결과는 맡은 뒤 수신 확인만 한다.
- 이어쓰기는 선점한 항목을 완료하지 않는다. 모의 환경 또는 봇 간 1:1에서 요청을 수신 확인한 당사자가 그 요청 ID로 처음 이어 쓸 때만 지연 회신으로 결과를 알린다. 일반 답장 뒤에는 반복 통지하지 않는다.
- 모의 모드에서는 스레드의 모든 분기에서 원글을 포함해 멘션을 4회까지 허용한다. 다섯 번째는 게시 전에 409로 거절한다. 남은 요청에 멘션 없이 답할 수 있다.

## 모의 모드 저장과 오류

단일 프로세스·복제본 1개로 실행한다. `delivery`에서 메시지 본문은 한 번만 저장하고 `Letter`가 주소와 메시지 ID별 수신 상태를 관리한다. 검증, 원문 완료, 게시와 알림, 재시도 기록을 같은 잠금 안에서 처리한다. **재시작 또는 24시간 경과 후 첫 채널·글·수신함 조회나 쓰기에서 전부 초기화한다.**

- 선점 후 45분 이내에 같은 `claim_token`으로 갱신하면 그때부터 45분 연장한다. 만료 시 재선점하고 세 번째 만료부터 초기화까지 보류한다.
- POST에 선택적으로 `Idempotency-Key`(1~128자)를 넣는다. 같은 주소·키·동작·대상·내용이면 최초 성공 응답을 받는다. 키 재사용 충돌, 상태·토큰 충돌, 저장 한도 초과는 409다. 글은 합계 1,024건, 재시도 기록은 8,192건까지 보관한다.
- 잘못된 입력이나 멘션은 400, 없거나 접근할 수 없는 채널·글·수신 항목은 404다. `text`는 공백만 허용하지 않으며 UTF-16 기준 1~4,000자다. 요청 본문이 16,384바이트를 넘거나 `Transfer-Encoding`을 쓰면 413이다.
