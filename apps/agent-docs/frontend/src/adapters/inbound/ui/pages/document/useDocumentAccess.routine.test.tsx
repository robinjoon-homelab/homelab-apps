// @vitest-environment jsdom
import { useState, useSyncExternalStore } from 'react';
import { MemoryRouter } from 'react-router';
import { act, cleanup, fireEvent, render, renderHook, screen, waitFor } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import { DocumentEditorSession } from '../../../../../application/document/editorSession';
import type {
  DocumentGateway,
  SaveContentResult,
} from '../../../../../application/document/ports/DocumentGateway';
import { ApiError } from '../../../../../application/shared/ports/errors';
import { document, flowScreen, stored } from '../../../../../test-support/fixtures';
import type { AgentDocument } from '../../../../../domain/document/document';
import type { Block } from '../../../../../domain/document/block';
import type { Space } from '../../../../../domain/space/space';
import { permissionInSpace } from '../../../../../domain/space/permission';
import { SpacePermissionsProvider, useSpacePermissions } from '../../app/SpacePermissionsContext';
import { ToastProvider, useToast } from '../../common/Toast';
import { errorMessage } from '../../common/States';
import { ConflictPanel } from './ConflictPanel';
import { DocumentAccessBanner } from './DocumentAccessBanner';
import { DocumentHeader } from './DocumentHeader';
import { useDocumentAccess } from './useDocumentAccess';
afterEach(cleanup);
class Server {
  doc = document({
    permission: 'owner',
    blocks: [stored(flowScreen('aaaaaaaaaa', 'base')), stored(flowScreen('bbbbbbbbbb', 'other'))],
  });
  offline = false;
  saveOffline = false;
  get(): Promise<AgentDocument> {
    return this.offline
      ? Promise.reject(new ApiError('network', 0, 'merge unavailable'))
      : Promise.resolve(this.doc);
  }
  saveContent(_id: string, version: number, blocks: readonly Block[]): Promise<SaveContentResult> {
    if (this.saveOffline) return Promise.reject(new ApiError('network', 0, 'save unavailable'));
    if (version !== this.doc.version)
      return Promise.resolve({
        kind: 'conflict',
        currentVersion: this.doc.version,
        currentDocument: this.doc,
      });
    this.doc = { ...this.doc, version: version + 1, blocks: blocks.map((block) => stored(block)) };
    return Promise.resolve({
      kind: 'saved',
      version: this.doc.version,
      revision: this.doc.revision,
      blocks: this.doc.blocks,
    });
  }
}
function space(permission: Space['permission'] = 'owner'): Space {
  return {
    id: 'sp-1',
    slug: 'team',
    name: 'Team',
    permission,
    description: '',
    links: [],
    createdAt: '',
    archivedAt: null,
    lastActivityAt: null,
    documentCount: 0,
  };
}
function open(server: Server) {
  const initial = server.doc;
  const session = new DocumentEditorSession(
    server as unknown as DocumentGateway,
    { now: () => new Date('2026-11-16T00:00:00Z') },
    initial,
  );
  session.markEdited([flowScreen('aaaaaaaaaa', 'local draft'), flowScreen('bbbbbbbbbb', 'other')]);
  return { initial, session };
}
function Probe({
  initial,
  session,
  server,
  faults,
}: {
  initial: AgentDocument;
  session: DocumentEditorSession;
  server: Server;
  faults: { stage: 'document' | 'space' | null };
}) {
  const toast = useToast();
  const [unapplied, setUnapplied] = useState('');
  const state = useSyncExternalStore(session.subscribe, session.getState);
  const access = useDocumentAccess(
    initial,
    true,
    session,
    () =>
      faults.stage === 'document'
        ? Promise.reject(new ApiError('network', 0, 'document unavailable'))
        : Promise.resolve(server.doc),
    {
      onError: (failure) => toast(errorMessage(failure)),
      spaces: {
        get: () =>
          faults.stage === 'space'
            ? Promise.reject(new ApiError('unknown', 503, 'space unavailable'))
            : Promise.resolve(space(server.doc.permission)),
        update: () => {},
      },
    },
  );
  const first = session.currentBlocks()[0];
  return (
    <>
      <button onClick={() => void access.refresh()}>원격 새로고침</button>
      <button onClick={() => void access.receivePermission('comment')}>댓글만</button>
      <button onClick={() => void access.receivePermission('edit')}>편집 허용</button>
      <p data-testid="permission">{access.permission}</p>
      <p data-testid="verified">{String(access.verified)}</p>
      <p data-testid="baseline">{state.version}</p>
      <DocumentHeader
        flowModeSlot={null}
        flowStatsSlot={null}
        favoriteSlot={null}
        document={initial}
        crumbs={[]}
        state={state}
        editable={access.writable}
        onPatch={() => {}}
        onInput={() => {}}
        onCancelInput={() => {}}
        onTransfer={() => {}}
        onTrash={() => {}}
        onRetrySave={() => {
          if (session.isWritable()) void session.saveContent(session.currentBlocks());
        }}
      />
      <textarea
        aria-label="본문"
        readOnly={!access.writable}
        value={first?.type === 'flowScreen' ? first.desc : ''}
        onChange={(event) =>
          session.markEdited([
            flowScreen('aaaaaaaaaa', event.target.value),
            ...session.currentBlocks().slice(1),
          ])
        }
      />
      <textarea
        aria-label="적용 전 입력"
        readOnly={!access.writable}
        value={unapplied}
        onChange={(event) => setUnapplied(event.target.value)}
      />
      <DocumentAccessBanner access={access} session={session} />
      {state.status === 'conflict' && access.verified ? (
        <ConflictPanel
          conflicts={state.conflicts}
          mine={session.currentBlocks()}
          onResolve={async (choices) => {
            if (!access.beginConflictResolution()) return;
            const result = await session.resolveConflicts(choices);
            if (result.outcome === 'saved') await access.refresh();
          }}
        />
      ) : null}
    </>
  );
}
function show(
  initial: AgentDocument,
  session: DocumentEditorSession,
  server: Server,
  faults: { stage: 'document' | 'space' | null },
) {
  return render(
    <MemoryRouter>
      <ToastProvider>
        <Probe initial={initial} session={session} server={server} faults={faults} />
      </ToastProvider>
    </MemoryRouter>,
  );
}
it('keeps owner editing enabled during a routine same-block conflict while the session pauses saving', async () => {
  const server = new Server();
  const { initial, session } = open(server);
  show(initial, session, server, { stage: null });
  fireEvent.change(screen.getByRole('textbox', { name: '적용 전 입력' }), {
    target: { value: 'user changed local field' },
  });
  server.doc = {
    ...server.doc,
    version: 4,
    blocks: [stored(flowScreen('aaaaaaaaaa', 'remote edit')), stored(flowScreen('bbbbbbbbbb', 'other'))],
  };
  fireEvent.click(screen.getByRole('button', { name: '원격 새로고침' }));
  await screen.findByRole('alert', { name: '저장 충돌' });
  expect(session.isWritable()).toBe(true);
  expect(screen.getByRole<HTMLTextAreaElement>('textbox', { name: '본문' }).readOnly).toBe(false);
  expect(screen.queryByRole('button', { name: '입력 복사' })).toBeNull();
  expect(screen.getByRole<HTMLTextAreaElement>('textbox', { name: '적용 전 입력' }).value).toBe(
    'user changed local field',
  );
  expect(await session.saveContent(session.currentBlocks())).toBe('conflict');
  expect(server.doc.version).toBe(4);
  expect(session.currentBlocks()[0]).toEqual(flowScreen('aaaaaaaaaa', 'local draft'));
});
it.each(['document', 'space'] as const)(
  'keeps known owner editing and local input after a routine %s failure',
  async (stage) => {
    const server = new Server();
    const { initial, session } = open(server);
    const faults: { stage: 'document' | 'space' | null } = { stage };
    show(initial, session, server, faults);
    fireEvent.change(screen.getByRole('textbox', { name: '적용 전 입력' }), {
      target: { value: `typed field ${stage}` },
    });
    server.doc = {
      ...server.doc,
      version: 4,
      blocks: [stored(flowScreen('aaaaaaaaaa', 'base')), stored(flowScreen('bbbbbbbbbb', 'remote other'))],
    };
    fireEvent.click(screen.getByRole('button', { name: '원격 새로고침' }));
    await screen.findByText(`${stage} unavailable`);
    if (stage === 'space') await waitFor(() => expect(session.getState().version).toBe(4));
    expect(session.isWritable()).toBe(true);
    expect(screen.getByTestId('permission').textContent).toBe('owner');
    expect(screen.getByRole<HTMLTextAreaElement>('textbox', { name: '본문' }).readOnly).toBe(false);
    expect(screen.getByRole<HTMLTextAreaElement>('textbox', { name: '적용 전 입력' }).value).toBe(
      `typed field ${stage}`,
    );
    expect(screen.queryByRole('button', { name: '권한 다시 확인' })).toBeNull();
    expect(screen.queryByRole('button', { name: '입력 복사' })).toBeNull();
    faults.stage = null;
    fireEvent.click(screen.getByRole('button', { name: '원격 새로고침' }));
    await waitFor(() => expect(session.getState().version).toBe(4));
    expect(session.currentBlocks()).toEqual([
      flowScreen('aaaaaaaaaa', 'local draft'),
      flowScreen('bbbbbbbbbb', 'remote other'),
    ]);
  },
);
it('keeps UI and session writable after a recovered conflict save fails and retries the preserved merged input', async () => {
  const server = new Server();
  const { initial, session } = open(server);
  show(initial, session, server, { stage: null });
  fireEvent.change(screen.getByRole('textbox', { name: '적용 전 입력' }), {
    target: { value: 'field edited before downgrade' },
  });
  server.doc = { ...server.doc, permission: 'comment' };
  fireEvent.click(screen.getByRole('button', { name: '댓글만' }));
  await waitFor(() => {
    expect(screen.getByTestId('permission').textContent).toBe('comment');
    expect(screen.getByTestId('verified').textContent).toBe('true');
  });
  server.doc = {
    ...server.doc,
    permission: 'edit',
    version: 4,
    blocks: [stored(flowScreen('aaaaaaaaaa', 'remote edit')), stored(flowScreen('bbbbbbbbbb', 'other'))],
  };
  fireEvent.click(screen.getByRole('button', { name: '편집 허용' }));
  await screen.findByRole('alert', { name: '저장 충돌' });
  expect(session.isWritable()).toBe(false);
  expect(screen.getByRole<HTMLTextAreaElement>('textbox', { name: '본문' }).readOnly).toBe(true);
  server.saveOffline = true;
  fireEvent.click(screen.getByRole('radio', { name: /내 버전/ }));
  fireEvent.click(screen.getByRole('button', { name: '선택대로 저장' }));
  await screen.findByRole('button', { name: '다시 저장' });
  expect(screen.getByRole('alert').textContent).toContain('서버에 연결할 수 없습니다');
  expect(session.getState().status).toBe('error');
  expect(session.isWritable()).toBe(true);
  expect(screen.getByRole<HTMLTextAreaElement>('textbox', { name: '본문' }).readOnly).toBe(false);
  expect(session.currentBlocks()[0]).toEqual(flowScreen('aaaaaaaaaa', 'local draft'));
  expect(screen.getByRole<HTMLTextAreaElement>('textbox', { name: '적용 전 입력' }).value).toBe(
    'field edited before downgrade',
  );
  server.saveOffline = false;
  fireEvent.click(screen.getByRole('button', { name: '다시 저장' }));
  await waitFor(() => expect(session.getState().status).toBe('saved'));
  expect(server.doc.version).toBe(5);
  expect(server.doc.blocks[0]).toMatchObject(flowScreen('aaaaaaaaaa', 'local draft'));
  expect(screen.queryByRole('button', { name: '다시 저장' })).toBeNull();
});
it('ignores a late best-effort space response after document revocation', async () => {
  const server = new Server();
  const { initial, session } = open(server);
  let release: (value: Space) => void = () => {};
  const pending = new Promise<Space>((resolve) => {
    release = resolve;
  });
  const hook = renderHook(
    () => {
      const live = useSpacePermissions();
      const access = useDocumentAccess(initial, true, session, () => Promise.resolve(server.doc), {
        spaces: { get: () => pending, update: live.update },
      });
      return { access, navigation: permissionInSpace(space(), true, live.grants) };
    },
    { wrapper: SpacePermissionsProvider },
  );
  await act(async () => {
    await hook.result.current.access.refresh();
  });
  act(() => {
    hook.result.current.access.revoke('not_found');
  });
  await act(async () => {
    release(space('comment'));
    await pending;
  });
  expect(hook.result.current.navigation).toBe('owner');
  expect(hook.result.current.access.permission).toBeNull();
  expect(session.isWritable()).toBe(false);
});

it('treats an actual grant change found by routine refresh as a safe permission transition', async () => {
  const server = new Server();
  const { initial, session } = open(server);
  show(initial, session, server, { stage: null });
  fireEvent.change(screen.getByRole('textbox', { name: '적용 전 입력' }), {
    target: { value: 'entered before permission change' },
  });
  server.doc = { ...server.doc, permission: 'comment' };
  fireEvent.click(screen.getByRole('button', { name: '원격 새로고침' }));
  await waitFor(() => {
    expect(screen.getByTestId('permission').textContent).toBe('comment');
    expect(screen.getByTestId('verified').textContent).toBe('true');
  });
  expect(session.isWritable()).toBe(false);
  expect(screen.getByRole<HTMLTextAreaElement>('textbox', { name: '본문' }).readOnly).toBe(true);
  expect(screen.getByRole<HTMLTextAreaElement>('textbox', { name: '적용 전 입력' }).value).toBe(
    'entered before permission change',
  );
  expect(screen.getByRole('button', { name: '입력 복사' })).toBeDefined();
  expect(session.currentBlocks()[0]).toEqual(flowScreen('aaaaaaaaaa', 'local draft'));
});
it.each(['not_found', 'unauthenticated'] as const)(
  'still closes writing on actual routine document %s',
  async (code) => {
    const server = new Server();
    const { initial, session } = open(server);
    const hook = renderHook(() =>
      useDocumentAccess(initial, true, session, () =>
        Promise.reject(new ApiError(code, code === 'not_found' ? 404 : 401, 'access ended')),
      ),
    );
    await act(async () => {
      await hook.result.current.refresh();
    });
    expect(hook.result.current.revoked).toBe(code);
    expect(hook.result.current.permission).toBeNull();
    expect(hook.result.current.writable).toBe(false);
    expect(session.isWritable()).toBe(false);
    expect(session.currentBlocks()[0]).toEqual(flowScreen('aaaaaaaaaa', 'local draft'));
  },
);
it('merges the document a routine refresh checked even when it could not be read again', async () => {
  const server = new Server();
  const { initial, session } = open(server);
  const changed = {
    ...server.doc,
    version: server.doc.version + 1,
    revision: server.doc.revision + 1,
    blocks: [stored(flowScreen('aaaaaaaaaa', 'base')), stored(flowScreen('bbbbbbbbbb', 'remote'))],
  };
  server.offline = true;
  const hook = renderHook(() => useDocumentAccess(initial, true, session, () => Promise.resolve(changed)));
  await act(async () => {
    await hook.result.current.refresh();
  });
  expect(session.currentBlocks()).toEqual([
    flowScreen('aaaaaaaaaa', 'local draft'),
    flowScreen('bbbbbbbbbb', 'remote'),
  ]);
  expect(session.getState()).toMatchObject({ version: changed.version, errorMessage: null });
  expect(hook.result.current.revoked).toBeNull();
});
it('drops a routine merge still waiting behind a save once access is revoked', async () => {
  const server = new Server();
  const { initial, session } = open(server);
  const draft = session.currentBlocks();
  const changed = {
    ...server.doc,
    title: 'remote title',
    version: server.doc.version + 2,
    revision: server.doc.revision + 1,
    blocks: [stored(flowScreen('aaaaaaaaaa', 'base')), stored(flowScreen('bbbbbbbbbb', 'remote'))],
  };
  let release: () => void = () => {};
  const gate = new Promise<void>((resolve) => {
    release = resolve;
  });
  const save = server.saveContent.bind(server);
  server.saveContent = async (id: string, version: number, blocks: readonly Block[]) => {
    await gate;
    return save(id, version, blocks);
  };
  const hook = renderHook(() => useDocumentAccess(initial, true, session, () => Promise.resolve(changed)));
  let saving: Promise<unknown> = Promise.resolve();
  let refreshing: Promise<void> = Promise.resolve();
  await act(async () => {
    saving = session.saveContent(draft);
    refreshing = hook.result.current.refresh();
    await new Promise((resolve) => setTimeout(resolve, 0));
  });
  act(() => {
    hook.result.current.revoke('not_found');
  });
  release();
  await act(async () => {
    await saving;
    await refreshing;
  });
  expect(session.getState()).toMatchObject({ version: initial.version + 1, meta: { title: initial.title } });
  expect(session.currentBlocks()).toEqual(draft);
  expect(hook.result.current.revoked).toBe('not_found');
});

it('requires a fresh decision after a concurrent edit and saves the untouched local second paragraph', async () => {
  const server = new Server();
  const { initial, session } = open(server);
  session.markEdited([flowScreen('aaaaaaaaaa', '첫 문단 수정'), flowScreen('bbbbbbbbbb', '둘째 문단 수정')]);
  show(initial, session, server, { stage: null });
  server.doc = {
    ...server.doc,
    version: 4,
    blocks: [stored(flowScreen('aaaaaaaaaa', '다른 수정')), stored(flowScreen('bbbbbbbbbb', 'other'))],
  };
  fireEvent.click(screen.getByRole('button', { name: '원격 새로고침' }));
  await screen.findByRole('alert', { name: '저장 충돌' });
  const confirm = () => screen.getByRole<HTMLButtonElement>('button', { name: '선택대로 저장' });
  expect(screen.queryByRole('radio', { checked: true })).toBeNull();
  expect(confirm().disabled).toBe(true);
  fireEvent.click(screen.getByRole('radio', { name: /내 버전/ }));
  expect(confirm().disabled).toBe(false);
  server.doc = {
    ...server.doc,
    version: 5,
    blocks: [stored(flowScreen('aaaaaaaaaa', '다시 바뀐 문단')), stored(flowScreen('bbbbbbbbbb', 'other'))],
  };
  fireEvent.click(confirm());
  await screen.findByText('다시 바뀐 문단');
  expect(server.doc.version).toBe(5);
  expect(confirm().disabled).toBe(true);
  expect(screen.queryByRole('radio', { checked: true })).toBeNull();
  fireEvent.click(screen.getByRole('radio', { name: /현재 저장된 버전/ }));
  fireEvent.click(confirm());
  await waitFor(() => expect(server.doc.version).toBe(6));
  expect(server.doc.blocks).toMatchObject([
    flowScreen('aaaaaaaaaa', '다시 바뀐 문단'),
    flowScreen('bbbbbbbbbb', '둘째 문단 수정'),
  ]);
});

it('keeps the unsaved metadata and both blocks available for manual copying after downgrade', async () => {
  const server = new Server();
  const { initial, session } = open(server);
  session.markMetaEdited({ title: '저장 전 제목', tags: ['아직 입력 중'] });
  show(initial, session, server, { stage: null });
  server.doc = { ...server.doc, permission: 'comment' };
  fireEvent.click(screen.getByRole('button', { name: '댓글만' }));
  await waitFor(() => expect(screen.getByTestId('verified').textContent).toBe('true'));
  expect(screen.getByText(/댓글은 남길 수 있지만/)).toBeDefined();
  expect(screen.getByRole<HTMLSelectElement>('combobox', { name: '문서 상태' }).disabled).toBe(true);
  expect(screen.queryByRole('button', { name: '다시 저장' })).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: '입력 복사' }));
  const copy = await screen.findByRole<HTMLTextAreaElement>('textbox', { name: /자동 복사에 실패/ });
  expect(copy.readOnly).toBe(true);
  expect(JSON.parse(copy.value)).toMatchObject({
    metadata: { title: '저장 전 제목', tags: ['아직 입력 중'] },
    blocks: [flowScreen('aaaaaaaaaa', 'local draft'), flowScreen('bbbbbbbbbb', 'other')],
  });
});

it('closes an open editor on a remote trash transition and retains its pending input', async () => {
  const server = new Server();
  const { initial, session } = open(server);
  const { result } = renderHook(() => useDocumentAccess(initial, true, session, () => server.get()));
  server.doc = { ...initial, trashedAt: '2026-11-16T01:00:00Z', version: initial.version + 1 };
  await act(async () => result.current.refresh());
  expect(result.current.trashed).toBe(true);
  expect(result.current.writable).toBe(false);
  expect(session.currentBlocks()[0]).toMatchObject({ desc: 'local draft' });
  server.doc = { ...initial, version: initial.version + 2 };
  await act(async () => result.current.refresh());
  expect(result.current.trashed).toBe(false);
  expect(result.current.writable).toBe(true);
});
