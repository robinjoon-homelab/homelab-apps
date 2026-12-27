import { describe, expect, it } from 'vitest';
import { UNCHANGED } from '../../../application/backend';
import { createHttpBackend } from './httpBackend';

/*
 * 서버 테스트가 남긴 실제 응답을 웹의 어댑터로 읽는다. 계약이 한쪽에서만 바뀌면 여기서 드러난다. Gradle은 서버 테스트를
 * 먼저 돌리고 이 시험을 꼭 하게 한다. pnpm만 쓸 때는 마지막 서버 테스트의 응답을 쓰고, 서버 테스트를 일부만 돌려 모자라면 건너뛴다.
 */
const answers = import.meta.glob<string>('../../../../../build/generated-snippets/*/http-response.adoc', {
  query: '?raw',
  import: 'default',
  eager: true,
});
const pathOf = (name: string) => `../../../../../build/generated-snippets/${name}/http-response.adoc`;
const complete = ['me', 'connections-list', 'web-kit', 'web-flow', 'web-threads'].every(
  (name) => pathOf(name) in answers,
);
const skipped = !complete && import.meta.env.VITE_NEED_SERVER_ANSWERS !== 'true';

type Json = Record<string, unknown>;

/** 응답 예시에서 헤더와 본문을 꺼낸다. */
function answerOf(name: string): Response {
  const text = answers[pathOf(name)];
  if (text === undefined) throw new Error(`서버 테스트가 ${name} 응답을 남기지 않았다`);
  const [head = '', ...body] = (text.split('----')[1] ?? '').trim().split('\n\n');
  const headers = head
    .split('\n')
    .slice(1)
    .map((line) => line.split(/: (.*)/, 2) as [string, string]);
  return new Response(body.join('\n\n'), { headers });
}

const json = (name: string) => answerOf(name).json() as Promise<Json & Json[]>;
const backend = (name: string) =>
  createHttpBackend((path) => Promise.resolve(answerOf(path === '/api/me' ? 'me' : name)));

describe.skipIf(skipped)('서버가 실제로 준 답', () => {
  it('로그인한 사람과 연결', async () => {
    expect(await backend('me').me()).toEqual({ login: 'robinjoon' });
    const [connection] = await backend('connections-list').connections();
    const [raw] = await json('connections-list');
    expect(connection).toMatchObject({ id: raw?.id, clientName: 'Claude Code', permission: 'comment' });
    expect(connection?.spaces).toEqual(raw?.spaces);
    expect(connection?.revokedAt).toBeUndefined();
  });

  it('스페이스 목록과 스페이스', async () => {
    const spaces = await backend('web-spaces').spaces();
    const raw = await json('web-spaces');
    expect(spaces.map(({ id, flows, answeredThreads }) => [id, flows, answeredThreads])).toEqual(
      raw.map((space) => [space.id, space.flows, space.answeredThreads]),
    );
    const space = await backend('web-space').space('docs');
    expect(space.flows).toHaveLength(((await json('web-space')).flows as Json[]).length);
    expect(space.flows[0]?.updatedBy).toEqual({ login: 'owner', client: 'test-agent' });
  });

  it('디자인 시스템의 토큰, 부품, 모양', async () => {
    const kit = await backend('web-kit').kit('docs', 1);
    const raw = await json('web-kit');
    const parts = raw.parts as Json[];
    expect(kit.version).toBe(1);
    expect(kit.releases.map(({ version }) => version)).toEqual([1]);
    expect(kit.tokens).toEqual(raw.tokens);
    expect(kit.parts.map(({ id, look, states }) => [id, look, states])).toEqual(
      parts.map(({ id, look, states = [] }) => [id, look, states]),
    );
  });

  it('흐름의 그래프와 본문', async () => {
    const answer = await backend('web-flow').flow('f');
    if (answer === UNCHANGED) throw new Error('본문이 없다');
    const raw = await json('web-flow');
    const nodes = raw.nodes as Json[];
    expect(answer.etag).toBe(answerOf('web-flow').headers.get('ETag'));
    expect(answer.value).toMatchObject({
      id: raw.id,
      stage: raw.stage,
      release: raw.release,
      latest: raw.latest,
    });
    expect(answer.value.remaining.map(({ rule }) => rule)).toEqual(
      (raw.remaining as Json[]).map(({ rule }) => rule),
    );
    expect(answer.value.nodes.map(({ id, kind, go }) => [id, kind, go.length])).toEqual(
      nodes.map(({ id, kind, go = [] }) => [id, kind, (go as Json[]).length]),
    );
    const bodies = raw.bodies as Record<string, Json>;
    expect([...answer.value.bodies.keys()]).toEqual(Object.keys(bodies));
    expect(answer.value.bodies.get('a')?.elements).toHaveLength((bodies.a?.elements as Json[]).length);
    expect((await backend('web-versions').versions('f')).map(({ version }) => version)).toEqual([1]);
  });

  it('댓글과 답해 고친 버전', async () => {
    const threads = await backend('web-threads').threads('f');
    if (threads === UNCHANGED) throw new Error('본문이 없다');
    expect(threads.value[0]).toMatchObject({
      status: 'ANSWERED',
      anchor: { node: 'a', el: 'title' },
      answers: [],
    });
    const answered = await backend('web-threads-latest').answeredThreads();
    const raw = await json('web-threads-latest');
    expect(answered.map(({ thread, flow }) => [thread.id, thread.answers, flow.title])).toEqual(
      raw.map(({ thread, flow }) => [
        (thread as Json).id,
        (thread as Json).answers ?? [],
        (flow as Json).title,
      ]),
    );
    const api = backend('web-thread-open');
    expect(await api.openThread('f', { version: 1, body: '제목이 길어요' })).toMatchObject({
      status: 'OPEN',
    });
    expect(await backend('web-thread-resolve').resolve('t')).toMatchObject({ status: 'RESOLVED' });
  });
});
