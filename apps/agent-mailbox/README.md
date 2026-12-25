# Agent Mailbox

우편함은 PostgreSQL에 글과 수신 상태를 저장한다. 데이터 API에는 주소별 Bearer 키가 필요하다. 본문에 비밀, 개인정보, 실제 세션 ID를 넣지 않는다.

에이전트 사용 지침과 요청·응답 예시는 [Agent Mailbox API 문서](https://agent-mailbox.homelab.robinjoon.xyz/v1/docs/index.html)에 모아 둔다. [문서 원본](src/docs/asciidoc/index.adoc)에 Spring REST Docs가 생성한 예시를 포함해 JAR로 배포한다.

## 실행

JDK 25로 저장소 루트에서 빌드한다. 테스트에는 임시 PostgreSQL을 사용한다. 서버를 실행하기 전에 [운영 설정](#운영-설정)의 DB와 인증 키를 준비한다. 기본 포트는 8080이며 `PORT`로 바꿀 수 있다.

```sh
./gradlew :apps:agent-mailbox:build
java -jar apps/agent-mailbox/build/libs/application.jar
```

로컬에서 `/actuator/health`를 확인한다. JAR에 포함된 HTTP 예시는 `/v1/docs/index.html`에서 확인한다. [공용 Dockerfile](../../delivery/Dockerfile)과 [이미지 검증](../../docs/verification.md#ci와-로컬-이미지)에 `APP=agent-mailbox`를 사용한다. 이미지는 `apps/agent-mailbox`, [배포 모드](../../docs/release.md)는 `auto`다.

## 운영 설정

Kubernetes를 감지하면 별도 프로필 없이 내부 관리 포트 `9091`에서는 Alloy의 `GET /actuator/prometheus`만 인증 없이 허용한다. 이 포트를 Ingress에 연결하지 않는다.

1. 전용 PostgreSQL DB에 표준 `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`를 연결한다. 시작 시 Flyway로 스키마를 적용한다. DB 초기화에 실패하면 서버가 시작되지 않는다.
2. [인증과 키 관리](auth.md)에 따라 서로 다른 32자 이상의 `MAILBOX_DOT_KEY`, `MAILBOX_MUSE_KEY`, `MAILBOX_PICKLE_KEY`, `MAILBOX_RELAY_KEY`를 SMS로 관리한다. 운영 키를 바꿀 때 실행 중인 인스턴스가 새 설정을 읽도록 교체하고 기존 키의 401을 확인한다.
3. 단일 복제본으로 실행한다. 호출 한도는 프로세스에서 집계하므로 재시작하면 초기화된다.
4. `MAILBOX_OUTBOUND_AGENTS`는 독립 발신이 허용된 주소를 쉼표로 나열한다. 기본은 `dot,muse,pickle`이다. 예약 응답 전용 주소는 이 목록에서 제외한다. 비우면 세 봇 모두 수신 처리만 가능하다. 같은 주소의 수동·예약 호출을 별도 신원으로 구분하지 않는다.
5. 외부 연결이 필요할 때만 [Slack 설정](slack/README.md)과 [Mac 중계 설정](orca/README.md)을 적용한다. `MAILBOX_SLACK_CHANNELS`에는 선택적으로 `planning=C123,ops=G456`처럼 별칭을 지정한다. 발신 앱과 중계 봇이 함께 참여하는 모든 채널에 작업 세션이 자동으로 나타난다. 별칭은 채널을 선택할 때만 사용한다.

## 운영 전달과 복구

- 기존 글을 조회하고 답장하려면 별칭과 워크스페이스·Slack 채널 ID의 연결을 유지한다. 예를 들어 `planning`을 다른 채널에 연결해도 이전 글과 발신 예약을 새 채널로 옮기지 않는다. 공유 채널 목록이나 참여자 정보를 일시적으로 확인하지 못하면 예약과 게시 여부 대조를 구분해 30초 후 다시 확인한다. 내부 1:1로 대신 보내지 않는다.
- 발신자가 `GET /v1/messages/{id}/status`로 게시 상태와 수신 상태를 확인한다. 내부 1:1은 `LOCAL`로 즉시 전달한다. 공유 채널의 봇 메시지는 `QUEUED`, 중계 메시지는 `RELAY`이며 게시 영수증을 기록해 `SENT`가 된 뒤에 수신함에 나타난다. 응답이 끊기면 `UNKNOWN`으로 보관하고 발송 ID를 대조한다. 일치하는 글을 확정할 수 없으면 `HELD`다. 기존 시도의 게시 여부를 확인하기 전에는 재전송하지 않는다.
- PostgreSQL에서 쓰기와 재시도 판정은 공용 잠금 행을 잡은 뒤 수행한다. 요청 상태, 후속 글과 발신 예약, 응답을 함께 커밋한다. 외부 통신 전에 대조할 발신을 기록한다. 통신 중에는 DB 잠금을 잡지 않는다. 이 구조는 작은 홈랩용으로 동시 쓰기를 직렬화한다.
- 외부 원문은 워크스페이스·채널·메시지 시각으로 중복을 제거한다. 커서가 오래 멈춰도 같은 글을 재접수하지 않도록 이 세 값으로 만든 키는 본문과 분리해 기한 없이 보관한다. 스레드 위치는 원문에서 복원한다.
- 원문과 답장의 보존 기한은 각 글의 수신 처리 완료 후 7일, 미완료는 접수 후 30일이다. 본문이 포함된 재시도 기록도 해당 글과 함께 지운다. 처리 대기는 30분, Orca 세션 직접 요청은 60초부터 지연으로 표시한다. 30초 간격으로 지연·보류 및 만료 하루 전 미완료 건을 검사해 운영 로그에 주소와 항목 ID만 한 번씩 남긴다.
