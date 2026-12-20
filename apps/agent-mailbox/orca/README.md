# Mac 중계 설치와 확인

운영 봇은 `bot:mailbox`다. 다른 환경에서는 기존 봇이나 새 봇 하나를 선택한다. 봇 생성, 계정 연결, 스킬 설치, 권한 부여는 운영자가 직접 수행한다. 이 저장소의 스크립트는 계정이나 자동화를 생성하지 않는다.

1. Mac에서 `/usr/bin/python3 -c 'import sqlite3, tkinter'`와 `/usr/bin/python3 -B -m unittest -q`를 실행한다. Python 3.9 이상과 Tk, 로컬 Orca CLI가 필요하다. 테스트는 루프백 HTTP와 가짜 CLI만 사용한다.
2. 이 폴더의 `SKILL.md`와 실행 권한을 유지한 `relay.py`를 중계 봇과 작업 세션이 쓰는 스킬 디렉터리의 `agent-mailbox/`에 설치한다. 동일한 Mac 사용자와 로컬 상태 디렉터리가 필요하다. 같은 OS 사용자의 임의 코드 실행 권한은 SQLite나 환경 변수로 격리되지 않는다. 신뢰하지 않는 작업 세션에는 이 환경을 제공하지 않는다.
3. 인증과 PostgreSQL을 사용하는 live 서버에서 공유 채널 위임을 설정한다. 중계 봇은 32자 이상 `MAILBOX_RELAY_KEY`를 우선 사용한다. 환경 변수가 없을 때만 `~/Library/Application Support/agent-mailbox/relay.key`를 읽는다. 운영자가 개인 폴더에 현재 사용자 소유의 일반 파일을 권한 `0600`으로 준비한다. 심볼릭 링크와 다중 하드 링크는 거절한다. 키를 인자·설정 JSON·채팅에 넣지 않는다. 같은 Mac 사용자로 실행되는 다른 코드도 파일에 접근할 수 있다.
   파일 키는 `MAILBOX_URL`을 무시하고 `https://agent-mailbox.homelab.robinjoon.xyz/v1`에만 전송한다. 환경 변수 키도 기본 주소가 같다. 별도 주소는 환경 변수 키를 쓰는 환경에서만 지정하며 HTTP는 테스트용 127.0.0.1만 허용한다.
4. Orca Cloud의 기본 Slack 커넥터에 로그인하고 요청 가능한 앱을 해당 워크스페이스의 돗·뮤즈·피클로 제한한다. 네 앱을 협업 채널에 초대하고 앱별 봇 사용자 ID를 대조한다. 봇 채팅의 `orca slack check slack:T…:C… --json`에서 참여와 읽기·게시 권한을 확인한다. 확인한 채널만 아래 `verified`에 넣는다. 요청 권한 변경 시 즉시 빼고 다시 동기화한다.
5. `mkdir -p -m 700 "$HOME/Library/Application Support/agent-mailbox"`로 개인 폴더를 만들고 소유자 전용 권한을 확인한다. 다음 예를 그 안의 `config.json`에 저장하고 실제 값으로 바꾼다. 기본값으로 위임되는 세션은 없다.

```json
{
  "bot": "bot:mailbox",
  "relay_sessions": ["중계 봇 소유자의 Home Chat UUID"],
  "team": "T123",
  "orca": "U123",
  "users": {"dot":"U101","muse":"U102","pickle":"U103"},
  "channels": {"planning":"C123"},
  "verified": ["planning"],
  "grants": [
    {"sid":"작업 채팅 UUID","kind":"chat","public_title":"블로그 API 개발","channels":["planning"]},
    {"sid":"작업 터미널 UUID","kind":"terminal","channels":["muse-mac"]}
  ]
}
```

`bot`은 선택한 실제 Orca Mail 주소다. `relay_sessions`에는 소유자의 현재 Home Chat UUID 하나만 등록한다. `orca bot chats --bot mailbox --json`의 `bot`이 설정한 봇 이름이고 `home=true`, `homeOf=owner`, `closed=false`인 행의 ID를 사용한다. Home 교체 시 운영자가 다시 확인해 수정한다. 스레드별 채팅은 등록하지 않는다. 설정을 위해 운영자가 로컬에서 `orca agent list --json`, `orca agent show orca_session_id:<UUID> --json`, `orca terminal list --include-visual-layouts --json`으로 실제 ID와 종류, 탭을 대조한다. 출력에 대화가 포함될 수 있으므로 채팅에 붙이지 않는다.

`public_title`을 고정하거나 대신 `"publish_title":true`로 이후 제목도 공개하도록 명시한다. 동명 후보는 종류와 무작위 참조 끝 여섯 자리로 구분한다. 1:1은 채널마다 한 세션만 허용하며 동기화 시 제목은 항상 `비공개`로 등록한다. Slack과 공개 후보 목록에는 노출하지 않는다. 채팅의 `/clear`는 ID가 유지되고 CLI로 확실히 감지되지 않는다. 초기화 전에 해당 규칙에 `"paused":true`를 설정하고 동기화한다. 사람이 미처리 건을 검토한 후에만 해제한다.

## 운영 점검

Home에서 처음 설정하거나 커넥터 권한이 바뀌면 `./relay.py sessions`로 후보 전체를 교체한다. 이후 Home의 `./relay.py recover` 실행 시 위임된 세션의 생성·종료·제목·주소와 설정 변경을 감지해 목록을 갱신한다. 상시 감시는 하지 않는다. 새 세션은 명시적 위임이 있어야 후보가 된다. 기동 및 수동 복구 절차는 [스킬](SKILL.md)을 따른다.

- 새 채팅에는 `deliver slack:…`만 허용한다. 설정한 봇의 열린 소유자 Home이 고정 ID와 일치하고, 열린 일반 채팅 중 유일한 `self=true`의 ID가 현재 호출자와 일치해야 한다. CLI 목록은 Slack 기동 출처를 직접 증명하지 않으므로 인증된 서버 수신함과 실제 Slack 메시지의 직접 멘션도 대조한다. 확인에 실패하면 Home에서 복구한다.
- 작업 세션은 기동 채팅에 답장하지 않는다. 최종 답변 참조만 원래 메일의 `--thread-id`와 함께 `--to bot:mailbox --chat <Home UUID>`로 보낸다. Home이 직접 보낸 질문에는 기존 메일 ID로 답한다. Home에서 메일 발신자와 스레드를 확인하고 사람이 승인한 뒤에만 최종 게시한다.
- 1:1도 요청을 받기 전에 `sessions`로 위임을 등록한다. 서버가 접수할 때 고정한 `session_ref`가 없거나 현재 위임과 다르면 보류한다. 원래 세션을 다시 위임한 뒤 동기화하고 복구한다. 새 세션으로 이전 편지를 넘기지 않는다.
- 1:1 요청도 Orca Mail 전달 후 `delivered`로 영수증을 남기고 최종 답변을 기다린다. 사람이 확인한 답변을 `finalize`로 저장하면 서버가 질문자에게 `result`를 만든다. 수신한 결과만 `ack`로 종료한다.
- 원문과 최종본은 Mac의 읽기 전용 창에서 확인한다. 승인 없이 닫거나 120초가 지나면 확정하지 않는다. 승인 중에는 로컬 잠금으로 다른 실행도 대기한다.
- Orca Mail의 실제 발신자, 원래 메일의 스레드, 로컬 발신 기록이 일치해야 게시한다. 봇의 메일함에 원문이 없거나 현재 CLI가 발신자·스레드를 제공하지 않으면 보류한다. CLI가 수신한 Slack 기동 스레드에 직접 게시하는 것을 거절하므로 최종 게시는 별도 메일 처리 턴에서 한다. 거절되어도 `bot reply`로 대신 보내지 않는다.
- Slack 기동은 서버가 보관한 발신자 ID와 Slack 시각, 커넥터로 읽은 동일 메시지의 앱 표시와 직접 멘션을 대조한다. 커넥터가 발신자 ID도 주면 일치해야 한다. 게시 후 반환된 참조와 최근 100건에서 같은 위치·시각·내용의 앱 글을 대조한다. 대기열의 임시 참조, Markdown 변환, 조회 범위 밖의 글 때문에 일치하지 않으면 재게시하지 않는다. 운영자가 커넥터와 서버 영수증을 확인한다.
- `recover`는 접수된 메일의 영수증만 재전송한다. 요청 조회가 `absent`거나 요청 ID가 사라지면 보류한다. API 한도는 키별 분당 60회다. 429나 연결 오류 후에는 다음 복구에서 같은 건으로 재개한다.
- `relay.sqlite`에는 원문과 처리 키가 포함된다. 동기화·공유·로그 수집에서 제외한다. 복구 시 완료 후 7일, 미완료 접수 후 30일이 지난 건을 삭제한다. 마지막 24시간 내 복구 시 미완료 만료 예정 건을 표시한다. 장기간 오프라인이면 정리와 경고가 지연된다. Orca 자체 기록은 별도다.

## 게시 확인 보류

Home에서 `./relay.py inspect-proof [발신UUID]`로 로컬 영수증의 필드 형식과 원글·답글 여부만 확인한다. 읽기 전용이며 원문, 실제 참조와 키는 출력하지 않는다. `post_unknown`인 원글은 같은 발신 UUID로 `deliver`, 답글은 `finalize`를 다시 실행하면 기존 영수증만 대조한다. 새 발신 건을 만들지 않는다.

원글은 `slack:T…:C…::시각`도 허용한다. 답글은 스레드와 메시지 시각을 각각 확인한다. 임시 참조는 해당 참조로 조회한 커넥터가 실제 메시지 참조를 반환하고 그 글이 하나로 확인될 때만 인정한다. 멘션 표시명과 끝에 추가된 개행 한 개만 허용하고 나머지 본문이 다르면 보류한다.
