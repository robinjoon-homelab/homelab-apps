import { shopBodies, shopNodes } from './bigFlow';
import { notesBodies, notesNodes, shareGaps, shareNodes, statsBodies, statsNodes } from './memoFlows';
import { memoParts, memoTokens } from './memoKit';

/*
 * 서버 없이 화면을 보려고 웹 계약대로 답하는 가짜 서버. HTTP 어댑터를 그대로 거치므로 JSON 읽기, 보안 토큰,
 * 304 처리도 함께 확인된다. 주소에 ?fake=slow, fail, offline, signed-out을 붙이면 그 상황을 흉내 낸다.
 */

type Json = Record<string, unknown>;

interface FakeThread {
  readonly id: string;
  readonly flow: string;
  status: string;
  readonly anchor: Json;
  readonly target?: string;
  readonly answers?: readonly number[];
  comments: { id: string; by: Json; at: string; editedAt?: string; body: string }[];
}

interface FakeFlow {
  readonly id: string;
  readonly space: string;
  readonly path: string;
  readonly versions: readonly Json[];
  /** 최신 버전이 맨 뒤에 있다. */
  readonly history: readonly Json[];
}

const owner = { login: 'robinjoon' };
const claude = { login: 'robinjoon', client: 'Claude Code' };
const codex = { login: 'robinjoon', client: 'Codex' };
const ago = (hours: number) => new Date(Date.now() - hours * 3_600_000).toISOString();

const spaces = [
  {
    id: '5b0a4c1e-0001-4000-8000-000000000001',
    slug: 'memo',
    name: '메모 앱',
    release: 2,
    remotes: ['github.com/example/memo'],
  },
  { id: '5b0a4c1e-0002-4000-8000-000000000002', slug: 'lab', name: '실험실', release: 2, remotes: [] },
  { id: '5b0a4c1e-0003-4000-8000-000000000003', slug: 'new', name: '새 스페이스', remotes: [] },
] as const;

const releases = [
  { version: 2, at: ago(30), by: claude },
  { version: 1, at: ago(400), by: codex },
];

function kit(version: string | null): Json | null {
  if (version === 'draft') {
    const draft = { name: 'ok', kind: 'COLOR', value: 'light-dark(#1b6b3a, #8fdcab)', usage: '끝난 일' };
    return { version: 'draft', releases, tokens: [...memoTokens, draft], parts: memoParts };
  }
  if (version === '1') return { version: 1, releases, tokens: memoTokens, parts: memoParts.slice(0, 8) };
  if (version === null || version === '2') {
    return { version: 2, releases, tokens: memoTokens, parts: memoParts };
  }
  return null;
}

/** 요소 1,000개짜리 화면. 그리는 시간을 재는 데 쓴다. */
function bigBody(count: number): Json {
  const rows = Array.from({ length: count / 2 - 2 }, (_, index) => ({
    el: `row-${index}`,
    part: 'note-row',
    inputs: { title: `메모 ${index + 1}`, date: '12월 26일' },
    slots: {
      actions: [{ el: `open-${index}`, part: 'button', inputs: { label: '열기' }, go: ['open'] }],
    },
  }));
  return {
    parts: count,
    elements: [
      {
        el: 'page',
        part: 'page',
        slots: {
          content: [
            { el: 'heading', part: 'title', inputs: { text: '메모 498개' } },
            { el: 'back', part: 'button', inputs: { label: '닫기' }, go: ['back'] },
            { el: 'rows', part: 'note-list', slots: { rows } },
          ],
        },
      },
    ],
  };
}

const bigNodes = [
  {
    id: 'start',
    kind: 'START',
    name: '시작',
    purpose: '',
    go: [{ id: 'enter', to: 'many', label: '열기', by: 'SYSTEM' }],
  },
  {
    id: 'many',
    kind: 'SCREEN',
    content: 'LIST',
    name: '요소 1,000개',
    purpose: '많은 요소를 그리는 시간을 잰다',
    go: [
      { id: 'open', to: 'one', label: '열기' },
      { id: 'back', to: 'end', label: '닫기' },
    ],
  },
  {
    id: 'one',
    kind: 'SCREEN',
    name: '메모',
    purpose: '',
    go: [{ id: 'return', to: 'many', label: '돌아가기' }],
  },
  { id: 'end', kind: 'END', name: '끝', purpose: '' },
];

const withoutLeave = notesNodes.map((node) =>
  node.id === 'notes' ? { ...node, name: '메모 (예전 이름)' } : node,
);

const flows: readonly FakeFlow[] = [
  {
    id: 'notes',
    space: 'memo',
    path: 'notes',
    versions: [
      { version: 12, summary: '삭제 실패 상태를 더함', by: claude, at: ago(1) },
      { version: 11, summary: '빈 목록의 안내 문구를 고침', by: codex, at: ago(26) },
      { version: 10, summary: '', by: claude, at: ago(200) },
    ],
    history: [
      {
        title: '메모',
        stage: 'COMPLETE',
        frame: 'PHONE',
        release: 1,
        nodes: withoutLeave,
        bodies: notesBodies,
      },
      {
        title: '메모',
        stage: 'COMPLETE',
        frame: 'PHONE',
        release: 2,
        nodes: withoutLeave,
        bodies: notesBodies,
      },
      {
        title: '메모',
        stage: 'COMPLETE',
        frame: 'PHONE',
        release: 2,
        nodes: notesNodes,
        bodies: notesBodies,
      },
    ],
  },
  {
    id: 'share',
    space: 'memo',
    path: 'notes/share',
    versions: [{ version: 3, summary: '받을 사람 고르기를 더함', by: codex, at: ago(5) }],
    history: [
      { title: '메모 공유', stage: 'DESIGN', frame: 'PHONE', release: 2, nodes: shareNodes, gaps: shareGaps },
    ],
  },
  {
    id: 'stats',
    space: 'memo',
    path: 'settings/stats',
    versions: [{ version: 5, summary: '추이를 직접 그림', by: claude, at: ago(50) }],
    history: [
      {
        title: '쓰기 통계',
        stage: 'SCREENS',
        frame: 'PHONE',
        release: 2,
        nodes: statsNodes,
        bodies: statsBodies,
        warnings: [{ rule: 'EXEMPTION_REPEATED', at: ['stats', 'trend'], values: ['stats', 'album'] }],
        violations: [{ rule: 'EXEMPTION_RATIO_EXCEEDED', at: ['album'], values: ['1', '5'] }],
      },
    ],
  },
  {
    id: 'big',
    space: 'lab',
    path: 'big',
    versions: [{ version: 1, summary: '성능 확인용', by: claude, at: ago(3) }],
    history: [
      {
        title: '많은 요소',
        stage: 'SCREENS',
        frame: 'PHONE',
        release: 2,
        nodes: bigNodes,
        bodies: { many: bigBody(1000) },
        remaining: [{ rule: 'BODY_MISSING', at: ['one'] }],
      },
    ],
  },
  {
    id: 'shop',
    space: 'lab',
    path: 'shop',
    versions: [{ version: 4, summary: '주문 내역을 더함', by: claude, at: ago(8) }],
    history: [
      {
        title: '쇼핑 앱',
        stage: 'COMPLETE',
        frame: 'PHONE',
        release: 2,
        nodes: shopNodes,
        bodies: shopBodies,
        warnings: [
          { rule: 'EXEMPTION_REPEATED', at: ['cart-failed'], values: ['cart-failed', 'orders-failed'] },
        ],
      },
    ],
  },
];

const threads: FakeThread[] = [
  {
    id: 't6',
    flow: 'shop',
    status: 'OPEN',
    anchor: { version: 4, node: 'cart-empty' },
    comments: [{ id: 'c9', by: owner, at: ago(4), body: '비었을 때 무엇을 살지 추천해 주면 좋겠어요.' }],
  },
  {
    id: 't1',
    flow: 'notes',
    status: 'ANSWERED',
    anchor: { version: 11, node: 'notes', el: 'write' },
    target: 'CHANGED',
    answers: [12],
    comments: [
      {
        id: 'c1',
        by: owner,
        at: ago(25),
        body: '새 메모 버튼이 너무 위에 있지 않나요? 한 손으로 누르기 어려워 보여요.',
      },
      {
        id: 'c2',
        by: claude,
        at: ago(24),
        body: '위쪽 줄은 스크롤해도 늘 보여서 두었습니다. 아래로 옮기면 목록의 마지막 줄을 가립니다.\n그래도 옮길까요?',
      },
    ],
  },
  {
    id: 't2',
    flow: 'notes',
    status: 'OPEN',
    anchor: { version: 12, node: 'delete-confirm' },
    comments: [
      {
        id: 'c3',
        by: owner,
        at: ago(2),
        body: '지운 메모를 되돌릴 수 있게 하면 이 팝업이 필요 없지 않을까요?',
      },
    ],
  },
  {
    id: 't3',
    flow: 'notes',
    status: 'OPEN',
    anchor: { version: 10, node: 'archive', el: 'restore' },
    target: 'DELETED',
    comments: [{ id: 'c4', by: owner, at: ago(210), body: '보관함에서 꺼내는 버튼이 안 보여요.' }],
  },
  {
    id: 't4',
    flow: 'notes',
    status: 'RESOLVED',
    anchor: { version: 11 },
    comments: [
      { id: 'c5', by: owner, at: ago(100), body: '로그인을 그만두면 어디로 가나요?' },
      { id: 'c6', by: codex, at: ago(99), body: '앱을 닫는 이동을 더했습니다.' },
    ],
  },
  {
    id: 't5',
    flow: 'stats',
    status: 'ANSWERED',
    anchor: { version: 5, node: 'stats', el: 'trend' },
    comments: [
      { id: 'c7', by: owner, at: ago(40), body: '이 선은 부품으로 만드는 게 낫지 않나요?' },
      { id: 'c8', by: claude, at: ago(39), body: '다음 디자인 시스템 버전에 차트 부품을 더하겠습니다.' },
    ],
  },
];

const connections: Json[] = [
  {
    id: 'k1',
    clientName: 'Claude Code',
    permission: 'edit',
    createdAt: ago(300),
    lastUsedAt: ago(1),
    expiresAt: ago(-24 * 60),
  },
  {
    id: 'k2',
    clientName: 'Codex',
    clientHost: 'localhost',
    permission: 'comment',
    spaces: [spaces[0].id],
    createdAt: ago(700),
    lastUsedAt: ago(26),
    expiresAt: ago(-24 * 20),
  },
  {
    id: 'k3',
    clientName: '예전 클라이언트',
    permission: 'read',
    createdAt: ago(3000),
    expiresAt: ago(800),
  },
];

const counts = (list: readonly FakeThread[]) => ({
  openThreads: list.filter((thread) => thread.status === 'OPEN').length,
  answeredThreads: list.filter((thread) => thread.status === 'ANSWERED').length,
});

function latestOf(flow: FakeFlow): number {
  return Number(flow.versions[0]?.version);
}

function flowJson(flow: FakeFlow, version: number): Json | null {
  const index = flow.versions.findIndex((candidate) => candidate.version === version);
  const content = flow.history[flow.history.length - 1 - index];
  const space = spaces.find((candidate) => candidate.slug === flow.space);
  if (index === -1 || content === undefined || space === undefined) return null;
  return {
    id: flow.id,
    space: { slug: space.slug, name: space.name },
    path: flow.path,
    version,
    latest: latestOf(flow),
    ...content,
  };
}

function flowSummary(flow: FakeFlow): Json {
  const [last] = flow.versions;
  const { title, stage } = flow.history.at(-1) ?? {};
  const own = threads.filter((thread) => thread.flow === flow.id);
  const { id, path } = flow;
  return {
    id,
    path,
    title,
    stage,
    version: latestOf(flow),
    updatedAt: last?.at,
    updatedBy: last?.by,
    ...counts(own),
  };
}

let nextId = 100;
const newId = () => `n${(nextId += 1)}`;
const now = () => new Date().toISOString();
const publicThread = ({ id, status, anchor, target, answers, comments }: FakeThread): Json => ({
  id,
  status,
  anchor,
  target,
  answers,
  comments,
});

type Handler = (match: readonly string[], url: URL, body: Json) => Json | readonly Json[] | null;

const routes: readonly (readonly [method: string, path: RegExp, handle: Handler])[] = [
  ['GET', /^\/api\/me$/, () => ({ ...owner, csrfToken: 'fake' })],
  [
    'GET',
    /^\/api\/spaces$/,
    () =>
      spaces.map((space) => {
        const own = flows.filter((flow) => flow.space === space.slug).map((flow) => flow.id);
        return {
          ...space,
          flows: own.length,
          ...counts(threads.filter((thread) => own.includes(thread.flow))),
        };
      }),
  ],
  [
    'GET',
    /^\/api\/spaces\/([^/]+)$/,
    ([slug]) => {
      const space = spaces.find((candidate) => candidate.slug === slug);
      if (space === undefined) return null;
      const own = flows.filter((flow) => flow.space === slug);
      return { ...space, draftChanged: slug === 'memo', flows: own.map(flowSummary) };
    },
  ],
  [
    'GET',
    /^\/api\/spaces\/([^/]+)\/kit$/,
    ([slug], url) => {
      const space = spaces.find((candidate) => candidate.slug === slug);
      const version = url.searchParams.get('version');
      if (space === undefined) return null;
      if ('release' in space) return kit(version);
      // 발행한 적이 없으면 버전을 생략해도 초안을 준다.
      return version === null || version === 'draft' ? { version: 'draft' } : null;
    },
  ],
  [
    'GET',
    /^\/api\/flows\/([^/]+)$/,
    ([id], url) => {
      const flow = flows.find((candidate) => candidate.id === id);
      return flow === undefined
        ? null
        : flowJson(flow, Number(url.searchParams.get('version') ?? latestOf(flow)));
    },
  ],
  [
    'GET',
    /^\/api\/flows\/([^/]+)\/versions$/,
    ([id]) => flows.find((flow) => flow.id === id)?.versions ?? null,
  ],
  [
    'GET',
    /^\/api\/flows\/([^/]+)\/threads$/,
    ([id]) =>
      flows.some((flow) => flow.id === id)
        ? threads.filter((thread) => thread.flow === id).map(publicThread)
        : null,
  ],
  [
    'GET',
    /^\/api\/threads$/,
    (_, url) =>
      threads
        .filter((thread) => thread.status === url.searchParams.get('status'))
        .toSorted((a, b) => (b.comments.at(-1)?.at ?? '').localeCompare(a.comments.at(-1)?.at ?? ''))
        .slice(0, 20)
        .map((thread) => {
          const flow = flows.find((candidate) => candidate.id === thread.flow);
          const space = spaces.find((candidate) => candidate.slug === flow?.space);
          return {
            thread: publicThread(thread),
            flow: { id: flow?.id, title: flow?.history.at(-1)?.title },
            space: { slug: space?.slug, name: space?.name },
          };
        }),
  ],
  [
    'POST',
    /^\/api\/flows\/([^/]+)\/threads$/,
    ([flow = ''], _, { body, ...anchor }) => {
      const comment = { id: newId(), by: owner, at: now(), body: String(body) };
      const thread: FakeThread = { id: newId(), flow, status: 'OPEN', anchor, comments: [comment] };
      threads.push(thread);
      return publicThread(thread);
    },
  ],
  [
    'POST',
    /^\/api\/threads\/([^/]+)\/(comments|resolve|reopen)$/,
    ([id, action], _, { body }) => {
      const thread = threads.find((candidate) => candidate.id === id);
      if (thread === undefined) return null;
      thread.status = action === 'resolve' ? 'RESOLVED' : 'OPEN';
      if (action === 'comments') {
        thread.comments = [...thread.comments, { id: newId(), by: owner, at: now(), body: String(body) }];
      }
      return publicThread(thread);
    },
  ],
  ['PATCH', /^\/api\/comments\/([^/]+)$/, ([id = ''], _, { body }) => changeComment(id, String(body))],
  ['DELETE', /^\/api\/comments\/([^/]+)$/, ([id = '']) => changeComment(id, null)],
  ['GET', /^\/api\/connections$/, () => connections],
  [
    'DELETE',
    /^\/api\/connections\/([^/]+)$/,
    ([id]) => {
      const connection = connections.find((candidate) => candidate.id === id);
      if (connection === undefined) return null;
      connection.revokedAt = now();
      return {};
    },
  ],
];

function changeComment(id: string, body: string | null): Json | null {
  const thread = threads.find((candidate) => candidate.comments.some((comment) => comment.id === id));
  if (thread === undefined) return null;
  thread.comments =
    body === null
      ? thread.comments.filter((comment) => comment.id !== id)
      : thread.comments.map((comment) =>
          comment.id === id ? { ...comment, body, editedAt: now() } : comment,
        );
  if (thread.comments.length === 0) threads.splice(threads.indexOf(thread), 1);
  return publicThread(thread);
}

const respond = (status: number, body: unknown, etag?: string) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...(etag !== undefined && { ETag: etag }) },
  });

export function fakeAnswer(path: string, init: RequestInit): Response {
  const url = new URL(path, 'http://fake.local');
  const method = init.method ?? 'GET';
  const headers = new Headers(init.headers);
  if (method !== 'GET' && headers.get('X-CSRF-TOKEN') !== 'fake') return respond(403, { detail: 'CSRF' });
  for (const [allowed, pattern, handle] of routes) {
    const match = pattern.exec(url.pathname);
    if (match === null || allowed !== method) continue;
    const body = typeof init.body === 'string' ? (JSON.parse(init.body) as Json) : {};
    const found = handle(match.slice(1).map(decodeURIComponent), url, body);
    if (found === null) return respond(404, { detail: 'Not found' });
    const etag = `"${checksum(JSON.stringify(found))}"`;
    return headers.get('If-None-Match') === etag
      ? new Response(null, { status: 304 })
      : respond(200, found, etag);
  }
  return respond(404, { detail: 'Not found' });
}

function checksum(text: string): number {
  let sum = 7;
  for (let index = 0; index < text.length; index += 1)
    sum = (Math.imul(sum, 31) + text.charCodeAt(index)) | 0;
  return sum;
}

export async function fakeFetch(path: string, init: RequestInit): Promise<Response> {
  await new Promise((done) => setTimeout(done, 120));
  switch (new URLSearchParams(window.location.search).get('fake')) {
    case 'slow':
      return new Promise(() => undefined);
    case 'fail':
      return respond(503, { detail: '점검 중' });
    case 'offline':
      throw new TypeError('offline');
    case 'signed-out':
      return respond(401, { detail: 'Sign in' });
    default:
      return fakeAnswer(path, init);
  }
}
