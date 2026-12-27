// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fakeAnswer } from '../../../../fake/fakeServer';
import {
  drawnMarks,
  drawnParts,
  fillBrowserGaps,
  mockButton,
  mockText,
} from '../../../../test-support/browser';
import type { Fetch } from '../../../outbound/http/httpBackend';
import { createHttpBackend } from '../../../outbound/http/httpBackend';
import { App } from '../app/App';

fillBrowserGaps();

type Json = Record<string, unknown>;
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status });

const go = (id: string, to: string, extra: Json = {}): Json => ({ id, to, label: id, ...extra });
const button = (el: string, ...moves: string[]): Json => ({
  el,
  part: 'button',
  inputs: { label: el },
  go: moves,
});
const page = (...content: Json[]): Json => ({
  elements: [{ el: 'page', part: 'page', slots: { content } }],
  parts: 9,
});
const comment = (id: string, body: string): Json => ({
  id,
  by: { login: 'robinjoon' },
  at: '2026-12-01',
  body,
});
const thread = (id: string, body: string, extra: Json = {}): Json => ({
  id,
  status: 'OPEN',
  anchor: { version: 1, node: 'home' },
  comments: [comment(`${id}-1`, body)],
  ...extra,
});

/** 흐름 하나와 그 댓글만 바꿔 끼운 서버. 나머지는 예제 서버가 답한다. */
class Server {
  flow: Json = {
    id: 'case',
    space: { slug: 'memo', name: '메모' },
    title: '검토',
    version: 1,
    stage: 'COMPLETE',
    frame: 'PHONE',
    release: 2,
    nodes: [
      { id: 'home', kind: 'SCREEN', name: '홈', go: [go('next', 'next'), go('self', 'home')] },
      { id: 'next', kind: 'SCREEN', name: '다음', go: [go('back', 'home')] },
    ],
    bodies: {
      home: page(
        button('다음으로', 'next'),
        button('둘 중 하나', 'next', 'self'),
        button('새로 고침', 'self'),
      ),
      next: page(button('돌아가기', 'back')),
    },
  };
  threads: Json[] = [];
  sent: { readonly path: string; readonly body: Json }[] = [];
  parts: Json[] | undefined;
  respond: (path: string, init: RequestInit) => Response | undefined | Promise<undefined> = () => undefined;

  readonly fetch: Fetch = async (path, init) => {
    const answer = await this.respond(path, init);
    if (answer !== undefined) return answer;
    if (init.method === 'POST') {
      this.sent.push({ path, body: JSON.parse((init.body as string | undefined) ?? '{}') as Json });
    }
    if (path.startsWith('/api/flows/case?') || path === '/api/flows/case') return json(this.flow);
    if (path === '/api/flows/case/threads' && init.method !== 'POST') return json(this.threads);
    if (path === '/api/flows/case/threads') {
      const { body, ...anchor } = this.sent.at(-1)?.body ?? {};
      const opened = thread(`new-${this.sent.length}`, String(body), { anchor });
      this.threads.push(opened);
      return json(opened);
    }
    const action = /^\/api\/threads\/([^/]+)\/(resolve|reopen)$/.exec(path);
    if (action !== null) {
      const found = this.threads.find((candidate) => candidate.id === action[1]);
      if (found !== undefined) found.status = action[2] === 'resolve' ? 'RESOLVED' : 'OPEN';
      return json(found);
    }
    const answered = fakeAnswer(path, init);
    if (this.parts === undefined || !path.includes('/kit')) return answered;
    const kit = (await answered.json()) as Json;
    return json({ ...kit, parts: [...(kit.parts as Json[]), ...this.parts] });
  };
}

let server = new Server();
beforeEach(() => {
  server = new Server();
});

async function open(address = '/flows/case?node=home'): Promise<void> {
  window.history.replaceState(null, '', address);
  render(<App backend={createHttpBackend(server.fetch)} />);
  await screen.findByRole('heading', { level: 1 });
}
const region = () => screen.findByRole('region', { name: '화면' });
const panel = () => screen.getByRole('complementary', { name: '설명과 댓글' });
const showThreads = () => fireEvent.click(within(panel()).getByRole('button', { name: /^댓글 \d/ }));
const target = () => within(panel()).getByRole<HTMLSelectElement>('combobox', { name: '대상' });
const targetText = () => target().selectedOptions[0]?.textContent;
const writing = () => within(panel()).getByPlaceholderText<HTMLTextAreaElement>('새 댓글');
const write = (text: string) => fireEvent.change(writing(), { target: { value: text } });
const send = () => fireEvent.click(within(panel()).getByRole('button', { name: '댓글 달기' }));

/** 15초마다 하는 확인을 바로 일으킨다. */
async function check(): Promise<void> {
  await act(async () => {
    document.dispatchEvent(new Event('visibilitychange'));
    await Promise.resolve();
  });
}

describe('댓글의 대상', () => {
  it('흐름 전체를 골라 두었어도 요소를 고르면 그 요소에 달린다', async () => {
    await open();
    await region();
    showThreads();
    fireEvent.change(target(), { target: { value: '1' } });
    expect(targetText()).toBe('흐름 전체');
    fireEvent.click(screen.getByRole('button', { name: '요소 고르기' }));
    fireEvent.click(mockButton('다음으로'));
    await waitFor(() => expect(targetText()).toBe('요소: 홈 › 버튼 ‘다음으로’'));
    write('이 버튼');
    send();
    await waitFor(() => expect(server.sent).toHaveLength(1));
    expect(server.sent[0]?.body).toEqual({ version: 1, node: 'home', el: '다음으로', body: '이 버튼' });
  });

  it('설명의 요소 목록에서 골라도 대상이 그 요소로 바뀐다', async () => {
    await open();
    await region();
    showThreads();
    fireEvent.change(target(), { target: { value: '1' } });
    fireEvent.click(within(panel()).getByRole('button', { name: '설명' }));
    fireEvent.click(within(panel()).getByText('버튼 ‘다음으로’'));
    showThreads();
    expect(targetText()).toBe('요소: 홈 › 버튼 ‘다음으로’');
  });

  it('쓰는 동안 시안을 따라가도 대상이 바뀌지 않고, 직접 고르면 바뀐다', async () => {
    await open('/flows/case?node=home&el=다음으로');
    await region();
    showThreads();
    write('쓰는 중');
    fireEvent.click(mockButton('다음으로'));
    await waitFor(() => expect(mockText()).toContain('돌아가기'));
    expect(targetText()).toBe('요소: 홈 › 버튼 ‘다음으로’');
    fireEvent.change(target(), { target: { value: '0' } });
    expect(targetText()).toBe('노드: 다음');
    fireEvent.click(screen.getByRole('button', { name: '요소 고르기' }));
    fireEvent.click(mockButton('돌아가기'));
    await waitFor(() => expect(targetText()).toBe('요소: 다음 › 버튼 ‘돌아가기’'));
    expect(writing().value).toBe('쓰는 중');
  });

  it('쓰는 사이에 대상이 없어지면 알리고, 새로 고르기 전에는 보내지 않는다', async () => {
    await open('/flows/case?node=home&el=다음으로');
    await region();
    showThreads();
    write('사라질 버튼');
    server.flow = { ...server.flow, version: 2, bodies: { home: page(button('다른 버튼', 'next')) } };
    await check();
    expect(await within(panel()).findByText(/댓글을 달던 자리.*없어졌습니다/)).toBeTruthy();
    expect(within(panel()).getByRole<HTMLButtonElement>('button', { name: '댓글 달기' }).disabled).toBe(true);
    fireEvent.change(target(), { target: { value: '0' } });
    expect(targetText()).toBe('노드: 홈');
    send();
    await waitFor(() =>
      expect(server.sent[0]?.body).toEqual({ version: 2, node: 'home', body: '사라질 버튼' }),
    );
  });

  it('새로 고쳐도 쓰던 글과 대상이 남고, 보내면 지운다', async () => {
    await open('/flows/case?node=home&el=다음으로');
    await region();
    showThreads();
    write('쓰다 만 글');
    cleanup();
    await open('/flows/case?node=next');
    await region();
    showThreads();
    expect(writing().value).toBe('쓰다 만 글');
    expect(targetText()).toBe('요소: 홈 › 버튼 ‘다음으로’');
    send();
    await waitFor(() => expect(writing().value).toBe(''));
    expect(window.sessionStorage).toHaveLength(0);
  });
});

describe('해결과 답글', () => {
  it('해결을 거듭 눌러도 다른 대화는 해결되지 않는다', async () => {
    server.threads = [thread('a', '첫 대화'), thread('b', '둘째 대화')];
    let release: () => void = () => undefined;
    server.respond = (path) =>
      path.endsWith('/resolve')
        ? new Promise<undefined>((done) => (release = () => done(undefined)))
        : undefined;
    await open();
    await region();
    showThreads();
    const [first] = within(panel()).getAllByRole<HTMLButtonElement>('button', { name: '해결' });
    if (first === undefined) throw new Error('해결 버튼이 없다');
    fireEvent.click(first);
    await waitFor(() => expect(first.disabled).toBe(true));
    fireEvent.click(first);
    await act(async () => {
      release();
      await Promise.resolve();
    });
    // 해결한 카드가 그 자리에 남아 다음 대화의 버튼이 올라오지 않는다.
    expect(await within(panel()).findByText('해결함')).toBeTruthy();
    const cards = within(panel()).getAllByRole('article');
    expect(cards.map((card) => within(card).queryByText('해결함') !== null)).toEqual([true, false]);
    expect(server.sent.map(({ path }) => path)).toEqual(['/api/threads/a/resolve']);
  });

  it('해결 버튼이 있던 자리에 다시 열기를 두지 않는다', async () => {
    server.threads = [thread('a', '물음')];
    await open();
    await region();
    showThreads();
    const card = within(panel()).getByRole('article');
    const actions = card.querySelector<HTMLElement>('.actions');
    fireEvent.click(within(card).getByRole('button', { name: '해결' }));
    const reopen = await within(card).findByRole('button', { name: '다시 열기' });
    expect(actions?.contains(reopen)).toBe(false);
    expect(actions?.querySelectorAll('button')).toHaveLength(1);
    expect(actions?.textContent).toBe('답글해결했습니다');
  });

  it('해결한 카드는 다른 노드로 가면 치우고, 돌아와도 다시 보이지 않는다', async () => {
    server.threads = [thread('a', '물음')];
    await open();
    await region();
    showThreads();
    fireEvent.click(within(panel()).getByRole('button', { name: '해결' }));
    await within(panel()).findByText('해결함');
    fireEvent.click(mockButton('다음으로'));
    await waitFor(() => expect(within(panel()).queryByRole('article')).toBeNull());
    fireEvent.click(mockButton('돌아가기'));
    await waitFor(() => expect(mockText()).toContain('다음으로'));
    expect(within(panel()).queryByRole('article')).toBeNull();
  });

  it('답글을 쓰는 동안 다른 곳에서 해결하거나 거르기를 바꿔도 칸이 남는다', async () => {
    server.threads = [thread('a', '물음', { anchor: { version: 1 } })];
    await open();
    await region();
    showThreads();
    fireEvent.click(await within(panel()).findByRole('button', { name: '답글' }));
    const reply = within(panel()).getByPlaceholderText<HTMLTextAreaElement>('답글');
    fireEvent.change(reply, { target: { value: '답하는 중' } });
    server.threads = [thread('a', '물음', { anchor: { version: 1 }, status: 'RESOLVED' })];
    await check();
    expect(await within(panel()).findByText('해결함')).toBeTruthy();
    fireEvent.click(within(panel()).getByRole('checkbox', { name: /노드만/ }));
    fireEvent.click(within(panel()).getByRole('checkbox', { name: /노드만/ }));
    expect(within(panel()).getByPlaceholderText('답글')).toBe(reply);
    expect(reply.value).toBe('답하는 중');
  });
});

describe('사람이 볼 곳과 지적', () => {
  const kinds = {
    gaps: [{ rule: 'KIT_MISSING', at: [] }],
    violations: [{ rule: 'EXEMPTION_RATIO_EXCEEDED', at: ['next'], values: ['3', '5'] }],
    warnings: [{ rule: 'EXEMPTION_REPEATED', at: ['home', 'x'], values: ['home', 'next'] }],
    remaining: [{ rule: 'TRANSITION_NOT_CONNECTED', at: ['next', 'back'] }],
  };

  it('이미지가 있는 화면, 예외, 건너뛴 검사를 노드를 열지 않고 보고 바로 간다', async () => {
    server.flow = {
      ...server.flow,
      nodes: [
        {
          id: 'home',
          kind: 'SCREEN',
          name: '홈',
          skips: [{ rule: 'EMPTY_STATE_MISSING', reason: '늘 있다' }],
        },
        { id: 'next', kind: 'SCREEN', name: '그림 화면' },
        { id: 'chart', kind: 'SCREEN', name: '통계' },
      ],
      bodies: {
        next: { elements: [{ el: 'shot', part: 'photo-grid', inputs: { photo: { asset: 'p' } } }], parts: 1 },
        chart: {
          elements: [
            {
              el: 'trend',
              exception: {
                reason: '차트가 없다',
                tried: ['button'],
                pieces: [{ kind: 'TEXT', content: '선' }],
              },
            },
          ],
          parts: 10,
          pieces: 1,
        },
      },
    };
    await open();
    await region();
    const menu = screen.getByText('사람이 볼 곳 3').closest('details') as HTMLElement;
    expect(within(menu).getByText('1개 가운데 이미지 1개')).toBeTruthy();
    expect(within(menu).getByText('이유: 늘 있다')).toBeTruthy();
    expect(within(menu).getByText('살펴본 부품: 버튼')).toBeTruthy();
    fireEvent.click(within(menu).getByText('통계 › trend'));
    await waitFor(() => expect(window.location.search).toBe('?node=chart&el=trend'));
    await waitFor(() => expect(drawnMarks()).toEqual(['trend exception', 'trend picked']));
    expect(within(panel()).getByText('부품 10, 직접 그린 것 1, 이미지 0')).toBeTruthy();
  });

  it('그래프만 보고 있어도 목록에서 누르면 그 자리의 화면을 연다', async () => {
    await open('/flows/stats');
    await region();
    fireEvent.click(
      within(screen.getByRole('group', { name: '보기' })).getByRole('button', { name: '그래프' }),
    );
    expect(screen.queryByRole('region', { name: '화면' })).toBeNull();
    fireEvent.click(screen.getByText('쓰기 통계 › trend'));
    await region();
    await waitFor(() => expect(drawnMarks()).toContain('trend exception'));
  });

  it('목록은 밖을 누르거나 Esc를 누르면 닫힌다', async () => {
    server.flow = { ...server.flow, ...kinds };
    await open();
    await region();
    const menu = screen.getByText('지적 4').closest('details') as HTMLDetailsElement;
    menu.open = true;
    fireEvent.pointerDown(within(menu).getByText('흐름 전체'));
    expect(menu.open).toBe(true);
    fireEvent.pointerDown(document.querySelector('.stage') as HTMLElement);
    expect(menu.open).toBe(false);
    menu.open = true;
    fireEvent.keyDown(document.body, { key: 'Escape' });
    expect(menu.open).toBe(false);
  });

  it('지적을 종류별로 구별한다', async () => {
    server.flow = { ...server.flow, ...kinds };
    await open();
    await region();
    const menu = screen.getByText('지적 4').closest('details') as HTMLElement;
    expect(
      within(menu)
        .getAllByRole('listitem', { hidden: true })
        .map((item) => item.textContent),
    ).toEqual([
      expect.stringMatching(/^흐름 전체빈틈/),
      expect.stringMatching(/^다음규칙 위반/),
      expect.stringMatching(/^다음 › back남은 일/),
      expect.stringMatching(/^홈 › 요소 x참고/),
    ]);
  });

  describe('좁은 폭', () => {
    fillBrowserGaps(390);

    it('첫 화면에서 지적의 수, 댓글의 수, 로그인 정보로 가는 길이 모두 보인다', async () => {
      server.flow = { ...server.flow, ...kinds };
      server.threads = [thread('a', '물음')];
      await open();
      await region();
      expect(screen.getByText('지적 4')).toBeTruthy();
      expect(screen.getByText(/사람이 볼 곳/)).toBeTruthy();
      expect(await screen.findByRole('button', { name: '댓글 1' })).toBeTruthy();
      expect(screen.getByRole('link', { name: 'robinjoon, 로그아웃' }).getAttribute('href')).toBe('/login');
    });

    it('그래프에서 노드를 누르면 그 화면으로 간다', async () => {
      await open();
      fireEvent.click(await screen.findByRole('button', { name: '그래프' }));
      fireEvent.click(await screen.findByRole('button', { name: '화면, 다음' }));
      await region();
      expect(mockText()).toContain('돌아가기');
    });
  });
});

describe('따라가기', () => {
  it('지난 물음은 자리를 옮기거나 자기 자신으로 가면 사라진다', async () => {
    await open();
    await region();
    const question = () => screen.queryByText('어느 이동을 따라갈까요?');
    fireEvent.click(mockButton('둘 중 하나'));
    expect(question()).toBeTruthy();
    fireEvent.click(mockButton('새로 고침'));
    await waitFor(() => expect(question()).toBeNull());
    fireEvent.click(mockButton('둘 중 하나'));
    fireEvent.click(mockButton('다음으로'));
    await waitFor(() => expect(mockText()).toContain('돌아가기'));
    fireEvent.click(screen.getByRole('button', { name: '뒤로' }));
    await waitFor(() => expect(mockText()).toContain('둘 중 하나'));
    expect(question()).toBeNull();
  });

  it('앱의 뒤로와 브라우저의 뒤로 가기가 같은 길을 되짚는다', async () => {
    window.history.pushState(null, '', '/connections');
    await open('/flows/case?node=home');
    await region();
    fireEvent.click(mockButton('다음으로'));
    await waitFor(() => expect(window.location.search).toContain('node=next'));
    fireEvent.click(screen.getByRole('button', { name: '뒤로' }));
    await waitFor(() => expect(window.location.search).toContain('node=home'));
    // 앱의 뒤로가 기록을 쌓았다면 앞으로 갈 곳이 없다.
    act(() => window.history.forward());
    await waitFor(() => expect(window.location.search).toContain('node=next'));
  });

  it('시안의 버튼으로 옮기면 초점이 새 화면으로 간다', async () => {
    await open();
    await region();
    const pressed = mockButton('다음으로');
    pressed.focus();
    fireEvent.click(pressed);
    await waitFor(() => expect(document.activeElement?.getAttribute('aria-label')).toBe('화면, 다음'));
  });

  it('키보드로 그래프를 줄여 모양이 바뀌어도 초점이 그 노드에 남는다', async () => {
    await open();
    await region();
    const focused = () => document.activeElement?.closest<HTMLElement>('.graph-node')?.dataset.node;
    const shrink = () => fireEvent.keyDown(document.activeElement as HTMLElement, { key: '-' });
    screen.getByRole('button', { name: '화면, 다음' }).focus();
    for (let times = 0; times < 6; times += 1) shrink();
    expect(document.querySelector('[data-size="shape"]')).toBeTruthy();
    expect(focused()).toBe('next');
    for (let times = 0; times < 6; times += 1) {
      fireEvent.keyDown(document.activeElement as HTMLElement, { key: '+' });
    }
    expect(document.querySelector('[data-size="full"]')).toBeTruthy();
    expect(focused()).toBe('next');
  });

  it('그래프를 건너뛰고 시안으로 갈 수 있다', async () => {
    await open();
    await region();
    fireEvent.click(screen.getByRole('button', { name: '그래프 건너뛰고 화면으로 가기' }));
    expect(document.activeElement?.getAttribute('aria-label')).toBe('화면, 홈');
  });

  it('이동이 있는 입력칸은 Enter로 따라가고 스페이스는 글자로 남긴다', async () => {
    server.parts = [
      { id: 'search', name: '검색칸', role: 'INPUT', look: { html: '<input type="search">', css: '' } },
    ];
    server.flow = { ...server.flow, bodies: { home: page({ el: 'find', part: 'search', go: ['next'] }) } };
    await open();
    await region();
    const input = drawnParts().at(-1)?.shadowRoot?.querySelector('input') as HTMLInputElement;
    fireEvent.keyDown(input, { key: ' ', composed: true });
    fireEvent.keyDown(input, { key: 'Enter', composed: true, isComposing: true });
    expect(window.location.search).toContain('node=home');
    fireEvent.keyDown(input, { key: 'Enter', composed: true });
    await waitFor(() => expect(window.location.search).toContain('node=next'));
  });

  it('키보드로 누를 수 없는 요소의 이동은 아래 목록에 나온다', async () => {
    const visible = vi.fn(() => false);
    Object.assign(HTMLElement.prototype, { checkVisibility: visible });
    try {
      server.flow = { ...server.flow, bodies: { home: page(button('숨은 버튼', 'next')) } };
      await open();
      await region();
      const moves = await screen.findByRole('group', { name: '화면에서 누를 수 없는 이동' });
      expect(within(moves).getByRole('button', { name: /next/ })).toBeTruthy();
    } finally {
      Reflect.deleteProperty(HTMLElement.prototype, 'checkVisibility');
    }
  });
});

describe('표시', () => {
  it('부품의 스타일과 토큰이 닿지 않는 곳에 그리고 걸러낸 부품도 알린다', async () => {
    server.parts = [
      {
        id: 'silent',
        name: '숨기는 부품',
        role: 'BODY',
        look: { html: '<p onclick="x()">글</p>', css: '.flow-notice, span, div { display: none; }' },
      },
    ];
    server.flow = { ...server.flow, bodies: { home: page({ el: 'a', part: 'silent' }) } };
    server.threads = [thread('t', '물음', { anchor: { version: 1, node: 'home', el: 'a' } })];
    await open('/flows/case?node=home&el=a');
    await region();
    await waitFor(() => expect(drawnMarks()).toEqual(['a filtered', 'a commented', 'a picked']));
    const surface = document.querySelector('.body-surface');
    expect(document.querySelector('.body-marks')?.closest('.body-surface')).toBeNull();
    expect(surface?.shadowRoot?.querySelector('[data-mark]')).toBeNull();
    expect(within(panel()).getByRole('link', { name: '숨기는 부품' }).getAttribute('href')).toBe(
      '/spaces/memo/kit?version=2#part-silent',
    );
  });
});

describe('표시의 자리', () => {
  it('요소의 크기는 그대로인데 자리만 밀려도 따라간다', async () => {
    await open('/flows/case?node=home&el=다음으로');
    await region();
    const host = mockButton('다음으로').getRootNode() as ShadowRoot;
    const place = (top: number) => {
      host.host.getBoundingClientRect = () => new DOMRect(40, top, 100, 40);
    };
    const mark = () => document.querySelector<HTMLElement>('[data-mark="picked"]')?.style.top;
    Object.defineProperties(document.querySelector('.body-surface'), {
      scrollWidth: { value: 390 },
      scrollHeight: { value: 844 },
    });
    place(100);
    await waitFor(() => expect(mark()).toBe('96px'));
    place(284);
    await waitFor(() => expect(mark()).toBe('280px'));
  });
});

describe('예전 버전과 지워진 흐름', () => {
  it('예전 버전을 열어도 읽던 댓글이 그대로 보이고, 돌아올 때 보던 자리를 지킨다', async () => {
    await open('/flows/notes?node=notes');
    await region();
    showThreads();
    fireEvent.click(within(panel()).getByRole('link', { name: '그때 화면 보기 (버전 11)' }));
    await screen.findByText(/예전 버전 11입니다/);
    expect(
      within(panel())
        .getByText(/새 메모 버튼이 너무 위에/)
        .closest('[hidden]'),
    ).toBeNull();
    const back = within(panel()).getByRole('link', { name: '지금 버전으로 가기' });
    expect(back.getAttribute('href')).toBe('/flows/notes?node=notes&el=write');
  });

  it('보던 흐름이 지워지면 연결 문제와 구별해 알린다', async () => {
    await open();
    await region();
    server.respond = (path) => (path.startsWith('/api/flows/case') ? json({}, 404) : undefined);
    await check();
    expect(await screen.findAllByText(/지워졌거나 더는 볼 수 없게 됐습니다/)).toBeTruthy();
    expect(mockText()).toContain('다음으로');
  });
});

describe('홈의 답한 댓글', () => {
  it('일부만 보이면 몇 개인지 알린다', async () => {
    server.respond = (path) =>
      path === '/api/spaces'
        ? json([{ id: 's', slug: 'memo', name: '메모 앱', flows: 3, answeredThreads: 25 }])
        : undefined;
    await open('/');
    expect(await screen.findByText(/^최신 2개만 보입니다/)).toBeTruthy();
  });

  it('최신순으로 보이고 누르면 그 자리를 댓글과 함께 연다', async () => {
    await open('/');
    const list = await screen.findByRole('region', { name: /에이전트가 답한 댓글 \d+개/ });
    const links = await within(list).findAllByRole('link');
    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/flows/notes?node=notes&el=write',
      '/flows/stats?node=stats&el=trend',
    ]);
    fireEvent.click(links[1] as HTMLElement);
    await region();
    expect(window.location.search).toBe('?node=stats&el=trend');
    expect(
      within(panel())
        .getByText(/다음 디자인 시스템 버전에 차트/)
        .closest('[hidden]'),
    ).toBeNull();
  });
});
