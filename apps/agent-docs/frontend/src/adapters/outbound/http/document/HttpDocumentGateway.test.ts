import { describe, expect, it } from 'vitest';
import { newElement, newFlow } from '../../../../domain/flow/flow';
import { document, flowScreen } from '../../../../test-support/fixtures';
import { PathTakenError } from '../../../../application/shared/ports/errors';
import { HttpClient } from '../shared/httpClient';
import { HttpDocumentGateway } from './HttpDocumentGateway';

const actor = { kind: 'agent', login: 'octocat', agent: { connectionId: 'c1', clientName: 'Claude Code' } };

function gatewayReturning(status: number, body: unknown): HttpDocumentGateway {
  const fetch = (): Promise<Response> =>
    Promise.resolve(
      new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json' } }),
    );
  return new HttpDocumentGateway(new HttpClient({ fetch, cookies: () => '' }));
}

describe('HttpDocumentGateway', () => {
  it('reads a versioned flow projection without a write or fabricated block hashes', async () => {
    const settings = {
      id: 'config01',
      type: 'flowDesign',
      design: { kind: 'settings', modelVersion: 4, id: 'settings' },
    };
    const fetch = (path: string, init?: RequestInit) =>
      Promise.resolve(
        path === '/api/documents/flow/flow-design/preview' && (init?.method ?? 'GET') === 'GET'
          ? Response.json({ version: 7, blocks: [{ ...settings, hash: 'a1b2c3d4' }] })
          : new Response(null, { status: 400 }),
      );
    const gateway = new HttpDocumentGateway(new HttpClient({ fetch, cookies: () => '' }));
    expect(await gateway.previewFlow('flow')).toEqual({ version: 7, blocks: [settings] });
  });

  it('creates a screen flow under the given path and sends its type', async () => {
    const input = {
      path: '기획/메모',
      title: '메모 화면 흐름',
      frame: 'phone' as const,
      idPrefix: 'M',
      opId: 'create-operation',
      blocks: newFlow('settings01', 'screen0001'),
    };
    const created = document({ title: input.title, path: input.path });
    const fetch = (path: string, init?: RequestInit) =>
      Promise.resolve(
        path === '/api/spaces/team/documents' &&
          init?.method === 'POST' &&
          init.body === JSON.stringify({ type: 'flow', ...input })
          ? Response.json(created, { status: 201 })
          : new Response(null, { status: 400 }),
      );
    const gateway = new HttpDocumentGateway(new HttpClient({ fetch, cookies: () => '' }));
    expect(await gateway.create('team', input)).toMatchObject({
      id: created.id,
      path: '기획/메모',
      title: '메모 화면 흐름',
    });
  });

  it('keeps the folder filter and collects every page of the document and trash listings', async () => {
    const fetch = (path: string) => {
      const url = new URL(path, 'http://local');
      const trash = url.pathname.endsWith('/trash');
      if (!trash && url.searchParams.get('folder') !== 'a/b') throw new Error('folder missing');
      const cursor = url.searchParams.get('cursor');
      const item = (id: string) => ({
        ...document({ id }),
        updatedBy: actor,
        trashedAt: '2026-11-19T00:00:00Z',
      });
      if (cursor === 'next-page') return Promise.resolve(Response.json([item('older')]));
      return Promise.resolve(Response.json([item('newest')], { headers: { 'X-Next-Cursor': 'next-page' } }));
    };
    const gateway = new HttpDocumentGateway(new HttpClient({ fetch, cookies: () => '' }));

    expect((await gateway.listInSpace('team', { under: 'a/b' })).map(({ id }) => id)).toEqual([
      'newest',
      'older',
    ]);
    expect((await gateway.listTrash('team')).map(({ id }) => id)).toEqual(['newest', 'older']);
  });

  it('confirms only the supplied version with a bodyless keepalive request', async () => {
    const fetch: typeof globalThis.fetch = (input, init) => {
      if (
        typeof input !== 'string' ||
        input !== '/api/documents/d1/finalize?baseVersion=11' ||
        init?.body !== undefined ||
        !init?.keepalive
      ) {
        return Promise.reject(new Error('invalid finalize request'));
      }
      return Promise.resolve(
        new Response(JSON.stringify({ version: 11, revision: 4, blocks: [] }), {
          status: 200,
          headers: { 'content-type': 'application/json' },
        }),
      );
    };
    const gateway = new HttpDocumentGateway(new HttpClient({ fetch, cookies: () => '' }));
    expect(await gateway.finalize('d1', 11)).toEqual({ kind: 'saved', version: 11, revision: 4, blocks: [] });
  });

  it('turns a path in use into an error naming that path, which a document moved along may hold', async () => {
    const gateway = gatewayReturning(409, {
      code: 'taken',
      detail: 'another document in the space already has the path billing/retry',
      path: 'billing/retry',
    });

    const refused = await gateway.patch('d1', 3, { path: 'billing' }).catch((error: unknown) => error);

    expect(refused).toBeInstanceOf(PathTakenError);
    expect((refused as PathTakenError).path).toBe('billing/retry');
    expect((refused as PathTakenError).message).toContain('billing/retry');
  });

  it('reads a revision written by the application itself', async () => {
    const [revision] = await gatewayReturning(200, [
      {
        revision: 1,
        actor: { kind: 'human', login: 'octocat', agent: null },
        source: 'system',
        summary: '폴더를 문서로 바꿈',
        changedBlockIds: [],
        createdAt: '2026-10-30T00:00:00Z',
        threadIds: [],
      },
    ]).revisions('d1');

    expect(revision?.source).toBe('system');
  });

  it('maps a flow with its settings, screens and elements and the block change list', async () => {
    const blocks = [...newFlow('settings01', 'screen0001'), newElement('element001', 'button', 390, 844)].map(
      (block, index) => ({ ...block, hash: `hash${index}` }),
    );
    const document = await gatewayReturning(200, {
      type: 'flow',
      id: 'd1',
      space: { id: 's1', slug: 'team', name: 'Team' },
      path: 'guides/setup',
      title: 'Setup',
      status: 'in_review',
      tags: ['ops'],
      assignee: null,
      version: 12,
      revision: 7,
      createdAt: '2026-10-01T00:00:00Z',
      updatedAt: '2026-10-18T00:00:00Z',
      trashedAt: null,
      blocks,
      blockChanges: [{ blockId: 'screen0001', actor, revision: 7, at: '2026-10-18T00:00:00Z' }],
    }).get('d1');

    expect(document.status).toBe('in_review');
    expect(document.blocks).toEqual(blocks);
    expect(document.blockChanges[0]?.actor.agent?.clientName).toBe('Claude Code');
  });

  it('rejects block types this client does not know instead of guessing', async () => {
    const gateway = gatewayReturning(200, {
      id: 'd1',
      space: { id: 's1', slug: 'team', name: 'Team' },
      path: 'p',
      title: 't',
      status: 'draft',
      version: 1,
      revision: 1,
      createdAt: '2026-10-01T00:00:00Z',
      updatedAt: '2026-10-01T00:00:00Z',
      blocks: [{ id: 'x000000000', type: 'future_block', html: '<b>' }],
    });
    await expect(gateway.get('d1')).rejects.toMatchObject({ code: 'unknown' });
  });

  it('returns the stored blocks and distinct version and revision', async () => {
    const warnings = [
      { blockId: 'a000000000', code: 'missingToken', detail: 'accent' },
      { blockId: 'b000000000', code: 'missingDescription' },
    ];
    const result = await gatewayReturning(200, {
      revision: 8,
      version: 14,
      warnings,
      blocks: [
        { ...flowScreen('a000000000', 'mine'), hash: '12345678' },
        { ...flowScreen('b000000000', 'agent edit'), hash: '9abcdef0' },
      ],
    }).saveContent('d1', 7, []);
    expect(result).toEqual({
      kind: 'saved',
      revision: 8,
      version: 14,
      warnings,
      blocks: [
        { ...flowScreen('a000000000', 'mine'), hash: '12345678' },
        { ...flowScreen('b000000000', 'agent edit'), hash: '9abcdef0' },
      ],
    });
  });

  it('returns the current document and version on stale writes', async () => {
    const currentDocument = document({ version: 14, revision: 8 });
    const result = await gatewayReturning(409, {
      currentVersion: 14,
      currentDocument: { ...currentDocument, space: undefined, blockChanges: undefined },
    }).saveContent('d1', 7, []);
    expect(result).toMatchObject({
      kind: 'conflict',
      currentVersion: 14,
      currentDocument: { version: 14, revision: 8, blocks: currentDocument.blocks },
    });
  });

  it('maps a diff with the blocks on both sides', async () => {
    const before = flowScreen('t000000000', '이전 설명');
    const after = flowScreen('t000000000', '새 설명');
    const diff = await gatewayReturning(200, {
      from: 3,
      to: 5,
      changes: [{ blockId: 't000000000', change: 'modified', before, after, changedCells: [] }],
      unified: '--- rev 3\n+++ rev 5\n',
    }).diff('d1', 3);
    expect(diff.changes[0]).toEqual({ blockId: 't000000000', change: 'modified', before, after });
    expect(diff.unified).toContain('+++ rev 5');
  });
  it('reads revision labels, code references and import provenance', async () => {
    const [revision] = await gatewayReturning(200, [
      {
        revision: 1,
        actor,
        source: 'mcp',
        summary: 'Imported',
        changedBlockIds: [],
        createdAt: '2026-10-18T00:00:00Z',
        threadIds: [],
        name: 'Review',
        codeReferences: [{ repository: 'owner/repo', commit: 'a'.repeat(40), pullRequest: 7 }],
        importProvenance: { tool: 'obsidian', originalPath: 'notes/one.md' },
      },
    ]).revisions('d1');
    expect(revision).toMatchObject({
      name: 'Review',
      codeReferences: [{ repository: 'owner/repo', pullRequest: 7 }],
      importProvenance: { tool: 'obsidian', originalPath: 'notes/one.md' },
    });
  });
});

it('reads the fixed transfer result including the unchanged document identity', async () => {
  const gateway = gatewayReturning(200, {
    documentId: 'same',
    space: { id: 'sp2', slug: 'destination', name: 'Destination' },
    path: 'guides/moved',
    version: 9,
    revision: 4,
    unchanged: false,
    alsoChanged: [],
  });
  expect(await gateway.transfer('same', 8, 'destination', 'guides/moved')).toEqual({
    documentId: 'same',
    space: { id: 'sp2', slug: 'destination', name: 'Destination' },
    path: 'guides/moved',
    version: 9,
    revision: 4,
  });
});

it('sends the base version with the whole body and with only the changed metadata', async () => {
  const fetch: typeof globalThis.fetch = (_input, init) => {
    if (typeof init?.body !== 'string') return Promise.reject(new Error('expected JSON request body'));
    const body: unknown = JSON.parse(init.body);
    expect(body).toEqual(
      init.method === 'PUT' ? { baseVersion: 3, blocks: [] } : { baseVersion: 4, title: 'Saved' },
    );
    const response =
      init.method === 'PUT'
        ? { version: 4, revision: 3, blocks: [] }
        : document({ title: 'Saved', version: 5 });
    return Promise.resolve(
      new Response(JSON.stringify(response), { headers: { 'content-type': 'application/json' } }),
    );
  };
  const gateway = new HttpDocumentGateway(new HttpClient({ fetch, cookies: () => '' }));
  expect(await gateway.saveContent('doc-1', 3, [])).toMatchObject({ kind: 'saved', version: 4 });
  expect(await gateway.patch('doc-1', 4, { title: 'Saved' })).toMatchObject({ title: 'Saved', version: 5 });
});

it('reads permission from the current document and never echoes it in metadata writes', async () => {
  const current = document({ permission: 'comment' });
  const http = new HttpClient({
    cookies: () => '',
    fetch: (_url, init) => {
      if (init?.method === 'PATCH') {
        if (typeof init.body !== 'string') return Promise.reject(new Error('JSON body required'));
        const body: unknown = JSON.parse(init.body);
        expect(body).not.toHaveProperty('permission');
      }
      return Promise.resolve(
        new Response(JSON.stringify(current), { headers: { 'content-type': 'application/json' } }),
      );
    },
  });
  const gateway = new HttpDocumentGateway(http);
  expect((await gateway.get(current.id)).permission).toBe('comment');
  expect(
    (
      await gateway.patch(current.id, current.version, { title: 'Title', permission: 'owner' } as {
        title: string;
      })
    ).permission,
  ).toBe('comment');
});
