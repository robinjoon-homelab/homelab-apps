import { describe, expect, it } from 'vitest';
import { errorKind } from '../../../application/apiError';
import { UNCHANGED } from '../../../application/backend';
import { createHttpBackend } from './httpBackend';

const json = (body: unknown, status = 200, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json', ...headers } });

const flowJson = {
  id: 'f1',
  space: { slug: 'memo', name: '메모' },
  path: 'notes',
  title: '메모',
  version: 12,
  latest: 13,
  stage: 'SCREENS',
  frame: 'PHONE',
  gaps: [{ rule: 'UNREACHABLE', at: ['trash'] }],
  nodes: [
    {
      id: 'list',
      kind: 'SCREEN',
      content: 'LIST',
      name: '메모 목록',
      go: [{ id: 'create', to: 'form', label: '새 메모', if: '로그인함' }],
    },
    { id: 'empty', kind: 'STATE', screen: 'list', state: 'EMPTY', name: '없음', frame: 'TABLET' },
  ],
  bodies: {
    list: {
      parts: 2,
      pieces: 1,
      elements: [
        {
          el: 'page',
          part: 'page',
          slots: {
            content: [
              {
                el: 'new',
                part: 'button',
                state: 'BUSY',
                inputs: { label: '새 메모', photo: { asset: 'a1' } },
              },
              { el: 'chart', exception: { reason: '없음', pieces: [{ kind: 'VECTOR', content: 'M0 0' }] } },
            ],
          },
        },
      ],
    },
  },
};

const backend = (respond: (path: string, init: RequestInit) => Response) =>
  createHttpBackend((path, init) => Promise.resolve(respond(path, init)));

describe('흐름 읽기', () => {
  it('생략한 필드를 기본값으로 채운다', async () => {
    const answer = await backend(() => json(flowJson, 200, { ETag: '"12"' })).flow('f1');
    if (answer === UNCHANGED) throw new Error('본문이 없다');
    const { value, etag } = answer;
    expect(etag).toBe('"12"');
    expect(value.gaps).toEqual([{ rule: 'UNREACHABLE', at: ['trash'], values: [] }]);
    expect(value.violations).toEqual([]);
    expect(value.nodes[0]?.go).toEqual([
      {
        id: 'create',
        to: 'form',
        by: 'USER',
        label: '새 메모',
        on: 'NEXT',
        condition: '로그인함',
        open: 'PAGE',
      },
    ]);
    expect(value.nodes[1]).toMatchObject({
      screen: 'list',
      state: 'EMPTY',
      frame: 'TABLET',
      go: [],
      skips: [],
    });
    expect(value.bodies.get('list')).toMatchObject({
      parts: 2,
      pieces: 1,
      elements: [
        {
          type: 'part',
          state: 'DEFAULT',
          slots: {
            content: [
              {
                type: 'part',
                state: 'BUSY',
                inputs: { photo: { asset: 'a1' } },
                hidden: false,
                repeat: false,
              },
              { type: 'exception', reason: '없음', tried: [], pieces: [{ kind: 'VECTOR', content: 'M0 0' }] },
            ],
          },
        },
      ],
    });
  });

  it('바뀌지 않았으면 본문 없이 알리고, 바뀌었으면 새 본문과 표식을 준다', async () => {
    const server = backend((_, init) =>
      new Headers(init.headers).get('If-None-Match') === '"12"'
        ? new Response(null, { status: 304 })
        : json(flowJson, 200, { ETag: '"12"' }),
    );
    expect(await server.flow('f1', { etag: '"12"' })).toBe(UNCHANGED);
    expect(await server.flow('f1', { etag: '"11"' })).toMatchObject({ etag: '"12"', value: { version: 12 } });
    const threads = backend(() => new Response(null, { status: 304 }));
    expect(await threads.threads('f1', '"1"')).toBe(UNCHANGED);
  });

  it('예전 버전과 특수 문자가 든 ID를 주소에 담는다', async () => {
    const server = backend((path) => json({ ...flowJson, title: path }));
    expect(await server.flow('a/b', { version: 3 })).toMatchObject({
      value: { title: '/api/flows/a%2Fb?version=3' },
    });
  });

  it('계약과 다른 값은 추측하지 않는다', async () => {
    const broken = { ...flowJson, nodes: [{ id: 'x', kind: 'PORTAL' }] };
    await expect(backend(() => json(broken)).flow('f1')).rejects.toMatchObject({ kind: 'unreadable' });
    await expect(backend(() => json([])).flow('f1')).rejects.toMatchObject({ kind: 'unreadable' });
    await expect(backend(() => new Response('<html>')).flow('f1')).rejects.toMatchObject({
      kind: 'unreadable',
    });
  });
});

describe('바꾸는 요청', () => {
  /** 로그인할 때마다 새 토큰을 주고, 낡은 토큰을 거절하는 서버. */
  const server = () => {
    let session = 1;
    const answer = (path: string, init: RequestInit) => {
      if (path === '/api/me') return json({ login: 'me', csrfToken: `token-${session}` });
      if (new Headers(init.headers).get('X-CSRF-TOKEN') !== `token-${session}`) {
        return json({ detail: 'Reload the page' }, 403);
      }
      if (init.method === 'DELETE') return new Response(null, { status: 204 });
      const comments = [{ id: 'c1', by: { login: 'me' }, at: '', body: init.body }];
      return json({ id: 't1', anchor: { version: 12 }, comments });
    };
    return { api: backend(answer), signInAgain: () => (session += 1) };
  };

  it('보안 토큰을 읽어 본문과 함께 보낸다', async () => {
    const answer = await server().api.openThread('f1', { version: 12, node: 'list', body: '안녕' });
    expect(JSON.parse(answer.comments[0]?.body ?? '')).toEqual({ version: 12, node: 'list', body: '안녕' });
    expect(answer).toMatchObject({ status: 'OPEN', target: 'SAME' });
  });

  it('다시 로그인해 토큰이 바뀌면 새로 읽어 보낸다', async () => {
    const { api, signInAgain } = server();
    await api.reply('t1', '하나');
    signInAgain();
    await expect(api.reply('t1', '둘')).resolves.toMatchObject({ id: 't1' });
  });

  it('새 토큰도 거절하면 그만두고 이유를 알린다', async () => {
    const refusing = backend((path) =>
      path === '/api/me' ? json({ login: 'me', csrfToken: 'x' }) : json({ detail: 'Wrong origin' }, 403),
    );
    await expect(refusing.reply('t1', '답')).rejects.toMatchObject({
      kind: 'forbidden',
      message: 'Wrong origin',
    });
  });

  it('본문이 없는 성공을 받는다', async () => {
    await expect(server().api.revokeConnection('c1')).resolves.toBeUndefined();
  });
});

describe('오류 구별', () => {
  it.each([
    [401, 'signedOut'],
    [404, 'notFound'],
    [400, 'refused'],
    [503, 'unavailable'],
  ])('%i은 %s', async (status, kind) => {
    const failed = await backend(() => new Response('x', { status }))
      .spaces()
      .catch(errorKind);
    expect(failed).toBe(kind);
  });

  it('연결하지 못하면 서버에 닿지 못한 것으로 본다', async () => {
    const offline = createHttpBackend(() => Promise.reject(new TypeError()));
    expect(await offline.me().catch(errorKind)).toBe('unavailable');
  });
});
