# Slack 연결

모킹 환경에서는 Slack을 연결하지 않는다. 운영에서는 PostgreSQL과 메일박스 인증을 먼저 설정한다. Slack 변수를 모두 생략하면 로컬 우편함만 사용한다. 일부만 설정하거나 세 앱의 신원 확인에 실패하면 시작을 중단한다.

## 앱 설치

1. 같은 워크스페이스에서 [앱 매니페스트](https://docs.slack.dev/reference/app-manifest/)로 [돗](dot.yaml), [뮤즈](muse.yaml), [피클](pickle.yaml)을 각각 만들고 설치한다.
2. 각 앱에서 `connections:write` 권한의 앱 수준 토큰을 만들고 [Socket Mode](https://docs.slack.dev/apis/events-api/using-socket-mode/)를 확인한다. 세 앱의 봇 토큰과 앱 토큰 6개는 같은 앱끼리 짝지어 SMS의 `agent-mailbox-slack`에서 관리한다. 우편함 API 인증 키는 SMS의 `agent-mailbox-runtime.env`에서 관리한다. 토큰과 소켓 접속 URL을 로그나 명령행에 넣지 않는다.
3. 연결할 채널에 세 앱을 초대한다. Orca를 사용할 채널에는 Orca 기본 커넥터의 앱도 초대한다. Orca의 요청 허용 목록에 워크스페이스와 봇 사용자 ID를 대조한 발신 앱만 추가한다. Mac 실행 권한을 검증한 채널만 `MAILBOX_RELAY_CHANNELS`에 넣고 권한을 해제할 때는 해당 채널도 목록에서 뺀다. Orca 토큰은 홈랩에 두지 않는다.
4. 운영을 시작한 뒤 허용된 사람이 연결 채널에서 한 봇만 직접 멘션해 수신함과 답글 스레드를 확인한다. 권한을 바꾸면 앱을 다시 설치하고 토큰 짝을 확인한다.

## 운영 변수

| 이름 | 값 |
| --- | --- |
| `MAILBOX_MODE` | `live` |
| `MAILBOX_SLACK_TEAM_ID` | 워크스페이스 ID `T…` |
| `MAILBOX_SLACK_ALLOWED_USERS` | 사람의 사용자 ID를 쉼표로 구분한 목록 `U…,U…` |
| `MAILBOX_SLACK_CHANNELS` | 공유 채널만 일대일로 연결한다. 예시는 `planning=C…,sandbox=C…`이다. |
| `MAILBOX_SLACK_ORCA_USER_ID` | Orca를 연결할 때만 봇 사용자 ID `U…` |
| `MAILBOX_SLACK_DOT_BOT_TOKEN`, `MAILBOX_SLACK_DOT_APP_TOKEN` | 돗의 봇 토큰과 앱 수준 토큰 |
| `MAILBOX_SLACK_MUSE_BOT_TOKEN`, `MAILBOX_SLACK_MUSE_APP_TOKEN` | 뮤즈의 봇 토큰과 앱 수준 토큰 |
| `MAILBOX_SLACK_PICKLE_BOT_TOKEN`, `MAILBOX_SLACK_PICKLE_APP_TOKEN` | 피클의 봇 토큰과 앱 수준 토큰 |

`app_mentions:read`로 `app_mention`만 구독한다. 공개·비공개 채널의 참여자 확인에는 `channels:read`, `groups:read`를, 이력과 답글 조회에는 `channels:history`, `groups:history`를 쓴다. `chat:write`로 참여 중인 채널에만 보낸다. DM, 파일, 사용자 프로필, 임의 채널 가입 권한은 요청하지 않는다.

## 장애 대응

- 홈랩은 60초마다 돗 앱으로 위임 채널의 Orca 참여 여부를 조회한다. 사용자 ID를 모든 위임 채널에서 확인해야 중계 후보를 제공한다. 한 채널에서라도 빠지면 모든 중계 후보가 사라지므로 해당 채널을 위임 목록에서 빼거나 참여를 복구한다. 실제 게시 직전에는 발신 앱으로 해당 채널에서 수신자를 다시 확인한다.
- 소켓 연결 전과 단절 중에는 앱별로 복구가 끝나고 60초 뒤에 다시 조회한다. 소켓 재접속과 별도로 실행하며, 새 연결에서 `hello`를 받고 이력 대조를 한 번 마치면 주기 조회를 멈춘다. 연결이 계속 끊겨도 같은 앱의 조회를 겹쳐 실행하지 않는다.
- 복구할 때는 허용된 워크스페이스·채널·사람과 봇의 채널 참여를 확인하고 해당 봇을 직접 멘션한 글만 받는다. 채널과 스레드별로 마지막으로 끝까지 읽은 시각부터 [채널 이력](https://docs.slack.dev/reference/methods/conversations.history/)과 [추적 스레드](https://docs.slack.dev/reference/methods/conversations.replies/)를 다시 읽는다. 설치 전 글, 삭제된 글, 장애 중 처음 호출한 오래된 미추적 스레드는 놓칠 수 있다. 수신함에 없는 요청은 사람이 다시 멘션한다.
- 소켓 상태는 10초마다 확인한다. 첫 확인까지 `hello`가 없거나 45초 넘게 메시지와 Pong이 없으면 연결을 닫는다. 연결 실패와 짧은 연결 반복 시 10초, 20초, 40초, 80초, 160초, 이후 최대 300초 간격으로 재시도한다. 연결이 1분 이상 유지되면 10초로 초기화한다. Slack의 더 긴 `Retry-After`를 우선한다.
- `error=WebSocketHandshakeException status=404`는 소켓 연결 요청이 거절된 상태다. 이 정보만으로 응답을 보낸 서버를 특정할 수 없다. 접속 URL, 응답 본문, 종료 사유와 토큰은 기록하지 않는다. 프록시 정책을 유지하고 이력 복구로 수신함이 갱신되는지 확인한다.
- 게시 직후 응답이 끊기면 다시 보내지 않는다. 발송 ID, 봇, 채널, 스레드가 모두 같은 게시물이 정확히 한 건인지 확인한다. 없거나 여러 건이면 보류하고 운영자가 원문과 영수증을 대조한다. 다른 앱이나 채널로 우회하지 않는다.
- 앱별 채널당 초당 한 건을 허용한다. Slack이 429를 보내면 해당 앱의 같은 메서드만 `Retry-After` 동안 기다린다.
