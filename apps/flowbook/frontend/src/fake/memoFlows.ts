/* 예제 흐름 세 개. 서버가 주는 JSON과 같은 모양이고, 기본값인 필드는 서버처럼 생략한다. */

type Json = Record<string, unknown>;

const go = (id: string, to: string, label: string, extra: Json = {}): Json => ({ id, to, label, ...extra });
const auto = (id: string, to: string, label: string, on = 'NEXT', extra: Json = {}): Json =>
  go(id, to, label, { by: 'SYSTEM', on, ...extra });

const put = (el: string, part: string, inputs: Json = {}, extra: Json = {}): Json => ({
  el,
  part,
  inputs,
  ...extra,
});
const button = (el: string, label: string, to: string | null, extra: Json = {}, inputs: Json = {}): Json =>
  put(el, 'button', { label, ...inputs }, { ...(to === null ? {} : { go: [to] }), ...extra });
const page = (...content: Json[]): Json => put('page', 'page', {}, { slots: { content } });
const drawn = (top: Json, parts: number, pieces = 0): Json => ({ elements: [top], parts, pieces });

const bar = (title: string, ...end: Json[]): Json =>
  put('bar', 'bar', {}, { slots: { start: [put('heading', 'title', { text: title })], end } });

const rows = (state = {}): Json =>
  put(
    'notes',
    'note-list',
    {},
    {
      slots: {
        rows: [
          put(
            'row',
            'note-row',
            { title: '장보기', date: '12월 26일', photo: { asset: 'sample-photo' } },
            {
              repeat: true,
              ...state,
              slots: { actions: [button('delete', '삭제', 'ask-delete', {}, { variant: 'danger' })] },
            },
          ),
          put('row-2', 'note-row', { title: '연말 정산 서류를 모아서 회사에 보내기', date: '12월 24일' }),
          put('row-3', 'note-row', { title: '읽을 책', date: '12월 20일' }),
        ],
      },
    },
  );

const listBody = drawn(
  page(
    bar('메모', button('write', '새 메모', 'write', {}, { variant: 'primary' })),
    rows(),
    button('leave', '닫기', 'leave'),
  ),
  8,
);

const formFields = (error = false): Json[] => [
  put(
    'title-field',
    'text-field',
    { label: '제목', hint: '무엇에 대한 메모인가요?', ...(error && { error: '제목을 적어 주세요' }) },
    { stay: '글자만 받는다', ...(error && { state: 'ERROR' }) },
  ),
  put('body-field', 'text-field', { label: '내용', multiline: true }, { stay: '글자만 받는다' }),
];

const formBody = (title: string, extra: Json[], actions: Json[], error = false): Json =>
  drawn(
    page(bar(title), ...extra, put('form', 'form', {}, { slots: { fields: formFields(error), actions } })),
    6 + extra.length,
  );

const saveButton = (to: string, label = '저장', extra: Json = {}): Json =>
  button('save', label, to, extra, { variant: 'primary' });

export const notesNodes: Json[] = [
  {
    id: 'start',
    kind: 'START',
    name: '앱 열기',
    purpose: '홈 화면의 아이콘을 누른다',
    go: [auto('open', 'signed-in', '앱을 연다')],
  },
  {
    id: 'signed-in',
    kind: 'DECISION',
    name: '로그인했나?',
    purpose: '지난번 로그인이 남아 있는지 본다',
    go: [
      auto('yes', 'notes-loading', '로그인이 남아 있음', 'SUCCESS'),
      auto('no', 'sign-in', '로그인이 없음', 'OTHERWISE', { if: '세션이 없거나 끝났을 때' }),
    ],
  },
  {
    id: 'sign-in',
    kind: 'EXTERNAL',
    name: '계정 서비스',
    purpose: '계정 서비스에서 로그인하고 돌아온다',
    go: [
      go('returned', 'signed-in', '로그인하고 돌아옴', { by: 'EXTERNAL', on: 'SUCCESS' }),
      go('gave-up', 'end', '로그인을 그만둠', { by: 'EXTERNAL', on: 'CANCELLED' }),
    ],
  },
  {
    id: 'notes',
    kind: 'SCREEN',
    content: 'LIST',
    name: '메모 목록',
    purpose: '적어 둔 메모를 훑고 고른다. 가장 최근에 고친 것이 위에 온다.',
    needs: ['LIST', 'ACTION'],
    go: [
      go('write', 'editor', '새 메모'),
      go('ask-delete', 'delete-confirm', '삭제', { open: 'POPUP' }),
      go('leave', 'end', '닫기', { open: 'CLOSE' }),
    ],
  },
  {
    id: 'notes-loading',
    kind: 'STATE',
    screen: 'notes',
    state: 'LOADING',
    name: '목록 불러오는 중',
    purpose: '메모를 가져오는 동안 기다리게 한다',
    go: [
      auto('loaded', 'notes', '불러옴', 'SUCCESS'),
      auto('nothing', 'notes-empty', '메모가 하나도 없음', 'NONE'),
      auto('load-failed', 'notes-failed', '불러오지 못함', 'FAILURE'),
    ],
  },
  {
    id: 'notes-empty',
    kind: 'STATE',
    screen: 'notes',
    state: 'EMPTY',
    name: '메모 없음',
    purpose: '첫 메모를 쓰게 한다',
    go: [go('write-first', 'editor', '첫 메모 쓰기')],
  },
  {
    id: 'notes-failed',
    kind: 'STATE',
    screen: 'notes',
    state: 'FAILED',
    name: '목록 불러오기 실패',
    purpose: '다시 불러오게 한다',
    go: [go('reload', 'notes-loading', '다시 불러오기')],
  },
  {
    id: 'editor',
    kind: 'SCREEN',
    content: 'FORM',
    name: '메모 쓰기',
    purpose: '제목과 내용을 적어 메모를 만든다',
    needs: ['FORM', 'INPUT'],
    go: [go('submit', 'editor-saving', '저장', { open: 'IN_PLACE' }), go('discard', 'notes', '취소')],
  },
  {
    id: 'editor-invalid',
    kind: 'STATE',
    screen: 'editor',
    state: 'INPUT_ERROR',
    name: '제목이 빠짐',
    purpose: '빠진 제목을 알리고 적은 내용은 지킨다',
    go: [go('resubmit', 'editor-saving', '다시 저장', { open: 'IN_PLACE' })],
  },
  {
    id: 'editor-saving',
    kind: 'STATE',
    screen: 'editor',
    state: 'SUBMITTING',
    name: '저장하는 중',
    purpose: '두 번 저장하지 않게 막는다',
    go: [auto('send', 'save', '저장 요청을 보냄')],
  },
  {
    id: 'editor-failed',
    kind: 'STATE',
    screen: 'editor',
    state: 'SUBMIT_FAILED',
    name: '저장 실패',
    purpose: '적은 내용을 지키고 다시 시도하게 한다',
    go: [go('retry', 'editor-saving', '다시 시도', { open: 'IN_PLACE' })],
  },
  {
    id: 'save',
    kind: 'PROCESS',
    name: '메모 저장',
    purpose: '메모를 저장한다',
    go: [
      auto('saved', 'notes', '저장함', 'SUCCESS'),
      auto('title-missing', 'editor-invalid', '제목이 비어 있음', 'DENIED', { open: 'IN_PLACE' }),
      auto('save-failed', 'editor-failed', '저장하지 못함', 'FAILURE', { open: 'IN_PLACE' }),
    ],
  },
  {
    id: 'delete-confirm',
    kind: 'SCREEN',
    name: '삭제 확인',
    purpose: '되돌릴 수 없음을 알리고 확인받는다',
    needs: ['DIALOG'],
    go: [go('confirm', 'delete', '삭제'), go('keep', 'notes', '취소', { open: 'CLOSE' })],
  },
  {
    id: 'delete',
    kind: 'PROCESS',
    name: '메모 삭제',
    purpose: '메모를 지운다',
    go: [
      auto('deleted', 'notes', '지움', 'SUCCESS', { open: 'CLOSE' }),
      auto('delete-failed', 'notes-failed', '지우지 못함', 'FAILURE'),
    ],
  },
  { id: 'end', kind: 'END', name: '앱 닫기', purpose: '하던 일을 마친다' },
];

export const notesBodies: Json = {
  notes: listBody,
  'notes-loading': drawn(page(bar('메모'), put('message', 'notice', { text: '불러오는 중' })), 2),
  'notes-empty': drawn(
    page(
      bar('메모'),
      put('message', 'notice', { text: '아직 메모가 없습니다', detail: '생각난 것을 바로 적어 보세요' }),
      button('first', '첫 메모 쓰기', 'write-first', {}, { variant: 'primary', wide: true }),
    ),
    3,
  ),
  'notes-failed': drawn(
    page(
      bar('메모'),
      put('message', 'notice', {
        text: '불러오지 못했습니다',
        detail: '연결을 확인하고 다시 시도하세요',
        tone: 'danger',
      }),
      button('reload', '다시 불러오기', 'reload', {}, { wide: true }),
    ),
    3,
  ),
  editor: formBody('메모 쓰기', [], [button('discard', '취소', 'discard'), saveButton('submit')]),
  'editor-invalid': formBody(
    '메모 쓰기',
    [],
    [button('discard', '취소', 'discard'), saveButton('resubmit')],
    true,
  ),
  'editor-saving': formBody('메모 쓰기', [], [saveButton('submit', '저장하는 중', { state: 'BUSY' })]),
  'editor-failed': formBody(
    '메모 쓰기',
    [
      put('message', 'notice', {
        text: '저장하지 못했습니다',
        detail: '적은 내용은 그대로 있습니다',
        tone: 'danger',
      }),
    ],
    [button('discard', '취소', 'discard'), saveButton('retry', '다시 시도')],
  ),
  'delete-confirm': drawn(
    put(
      'dialog',
      'dialog',
      { title: '메모를 지울까요?', text: '지운 메모는 되돌릴 수 없습니다.' },
      {
        slots: {
          actions: [
            button('keep', '취소', 'keep'),
            button('confirm', '삭제', 'confirm', {}, { variant: 'danger' }),
          ],
        },
      },
    ),
    3,
  ),
};

/** 아직 설계하는 흐름. 갈 수 없는 노드, 빠진 상태, 없는 도착지가 남아 있고 화면은 없다. */
export const shareNodes: Json[] = [
  {
    id: 'start',
    kind: 'START',
    name: '메모에서 시작',
    purpose: '메모를 보다가 공유를 고른다',
    go: [auto('open', 'people', '공유를 고름')],
  },
  {
    id: 'people',
    kind: 'SCREEN',
    content: 'LIST',
    name: '받을 사람 고르기',
    purpose: '함께 볼 사람을 고른다',
    needs: ['LIST', 'CHOICE'],
    skips: [{ rule: 'LOADING_STATE_MISSING', reason: '연락처는 기기에 이미 있어서 기다릴 일이 없다' }],
    go: [go('pick', 'send', '보내기'), go('invite', 'invite-form', '주소로 초대', { open: 'SHEET' })],
  },
  {
    id: 'send',
    kind: 'PROCESS',
    name: '공유 보내기',
    purpose: '고른 사람에게 알림을 보낸다',
    go: [auto('sent', 'done', '보냄', 'SUCCESS')],
  },
  {
    id: 'trash',
    kind: 'SCREEN',
    content: 'DETAIL',
    name: '받은 메모',
    purpose: '공유받은 메모를 읽는다',
    go: [],
  },
  { id: 'done', kind: 'END', name: '공유 끝', purpose: '원래 메모로 돌아간다' },
];

export const shareGaps: Json[] = [
  { rule: 'UNREACHABLE', at: ['trash'] },
  { rule: 'NO_WAY_TO_END', at: ['trash'] },
  { rule: 'TARGET_MISSING', at: ['people', 'invite'], values: ['invite-form'] },
  { rule: 'EMPTY_STATE_MISSING', at: ['people'] },
  { rule: 'FAILED_STATE_MISSING', at: ['people'] },
  { rule: 'FAILURE_MISSING', at: ['send'] },
  { rule: 'LOADING_STATE_MISSING', at: ['trash'] },
  { rule: 'FAILED_STATE_MISSING', at: ['trash'] },
  { rule: 'ROLE_MISSING', at: ['people'], values: ['CHOICE'] },
];

/** 부품이 없어 직접 그린 예외가 있는 흐름. */
export const statsNodes: Json[] = [
  {
    id: 'start',
    kind: 'START',
    name: '설정에서 시작',
    purpose: '설정에서 통계를 고른다',
    go: [auto('open', 'stats', '통계를 고름')],
  },
  {
    id: 'stats',
    kind: 'SCREEN',
    content: 'DETAIL',
    name: '쓰기 통계',
    purpose: '이번 달에 메모를 얼마나 썼는지 돌아본다',
    frame: 'TABLET',
    needs: ['HEADING', 'BODY'],
    skips: [
      { rule: 'LOADING_STATE_MISSING', reason: '기기에 쌓아 둔 값이라 바로 보인다' },
      { rule: 'FAILED_STATE_MISSING', reason: '서버를 부르지 않는다' },
    ],
    go: [go('back', 'end', '닫기'), go('photos', 'album', '사진 보기', { open: 'SHEET' })],
  },
  {
    id: 'album',
    kind: 'SCREEN',
    name: '사진 모아 보기',
    purpose: '메모에 붙은 사진만 모아 본다',
    go: [go('close', 'stats', '닫기', { open: 'CLOSE' })],
  },
  { id: 'end', kind: 'END', name: '설정으로 돌아감', purpose: '설정으로 돌아간다' },
];

const trend: Json = {
  kind: 'VECTOR',
  content: 'M0 120 L60 96 L120 104 L180 60 L240 72 L300 28 L360 44 L420 8 M0 140 H420',
};

export const statsBodies: Json = {
  stats: drawn(
    page(
      bar('쓰기 통계', button('photos', '사진 보기', 'photos')),
      put('summary', 'paragraph', { text: '12월에 메모 27개를 썼습니다. 지난달보다 9개 많습니다.' }),
      {
        el: 'trend',
        exception: {
          reason: '날마다 쓴 개수의 흐름을 보여 줄 차트 부품이 디자인 시스템에 없다',
          tried: ['note-list', 'paragraph'],
          pieces: [trend],
        },
      },
      put(
        'notes',
        'note-list',
        {},
        {
          slots: {
            rows: ['장보기', '읽을 책', '회의 준비', '여행 짐', '운동 기록', '연말 정산'].map(
              (title, index) => put(`top-${index}`, 'note-row', { title, date: `${12 - index}번 고침` }),
            ),
          },
        },
      ),
      put('note', 'paragraph', { text: '많이 고친 메모부터 보여 줍니다.', tone: 'quiet' }),
      button('back', '닫기', 'back'),
    ),
    11,
    1,
  ),
  album: drawn(
    page(
      bar('사진', button('close', '닫기', 'close')),
      put('photo', 'photo-grid', { photo: { asset: 'sample-photo' }, caption: '산책길' }),
      {
        el: 'trend-small',
        exception: {
          reason: '통계에서 온 것을 알리려고 추이를 작게 다시 그렸다',
          tried: ['photo-grid'],
          pieces: [trend],
        },
      },
    ),
    4,
    1,
  ),
};
