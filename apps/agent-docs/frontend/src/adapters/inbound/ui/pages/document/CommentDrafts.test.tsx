// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, expect, it, vi } from 'vitest';
import { fakeServicesOf } from '../../../../../config/fakeServices';
import { ServicesProvider } from '../../../../../config/ServicesContext';
import type { Anchor } from '../../../../../domain/thread/thread';
import { document as doc, human, paragraph, stored, thread } from '../../../../../test-support/fixtures';
import { MemoryStore } from '../../../../outbound/memory/shared/store';
import { SessionProvider } from '../../app/SessionContext';
import { DocumentPermissionContext } from './DocumentPermissionContext';
import { CommentRail } from './CommentRail';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

const me = { userId: 'u', login: 'robin', name: 'Robin', avatarUrl: '', owner: true };
const store = new MemoryStore(me);
const services = fakeServicesOf(store, 'UTC');

const ownComments = ['edit-1', 'edit-2'].map((id) => ({
  id,
  author: human(me.login),
  body: `원문 ${id}`,
  createdAt: '2026-10-18T09:00:00Z',
  editedAt: null,
  deleted: false,
}));

function rail(
  documentId: string,
  pending: Anchor | null,
  activeThreadId: string | null = null,
  permission: 'comment' | 'read' | null = 'comment',
  withComments = false,
) {
  return (
    <MemoryRouter>
      <ServicesProvider services={services}>
        <SessionProvider session={{ me, inboxVersion: 0, refreshInbox: () => undefined }}>
          <DocumentPermissionContext value={permission}>
            <CommentRail
              documentId={documentId}
              threads={['one', 'two'].map((id) =>
                thread({ id, documentId, comments: withComments && id === 'one' ? ownComments : [] }),
              )}
              filter="open"
              onFilter={() => {}}
              pending={pending}
              activeThreadId={activeThreadId}
              login={me.login}
              mentionLogins={[]}
              spaceSlug="team"
              aligned={false}
              measure={{ threadTop: () => null, anchorTop: () => null }}
              layoutVersion={0}
              actions={{
                reply: () => Promise.resolve(true),
                resolve: () => Promise.resolve(),
                reopen: () => Promise.resolve(),
                editComment: () => Promise.resolve(true),
                deleteComment: () => Promise.resolve(),
                startReanchor: () => {},
              }}
              onActivate={() => {}}
              onStart={async (body) =>
                pending !== null && (await services.threads.start(documentId, pending, body)).ok
              }
              onCancelPending={() => {}}
              onDocumentComment={() => {}}
            />
          </DocumentPermissionContext>
        </SessionProvider>
      </ServicesProvider>
    </MemoryRouter>
  );
}

const range = { kind: 'text' as const, blockId: 'a', start: 0, end: 2, quote: '반복' };
const cell = { kind: 'cell' as const, blockId: 'b', rowId: 'r1', columnId: 'c1', quote: '반복' };
it.each<[Anchor, Anchor]>([
  [{ kind: 'document' }, range],
  [range, { ...range, start: 4, end: 6 }],
  [cell, { ...cell, rowId: 'r2' }],
  [cell, { ...cell, columnId: 'c2' }],
])('keeps an unfinished comment with its precise target %j and separates %j', (first, second) => {
  const { rerender } = render(rail('doc-1', first));
  const text = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: /댓글을 남기세요/ });
  fireEvent.change(text(), { target: { value: '원래 위치의 댓글' } });
  rerender(rail('doc-1', second));
  expect(text().value).toBe('');
  expect(screen.getByRole<HTMLButtonElement>('button', { name: '댓글' }).disabled).toBe(true);
  fireEvent.change(text(), { target: { value: '새 위치의 댓글' } });
  rerender(rail('doc-2', first));
  expect(text().value).toBe('');
  rerender(rail('doc-1', first));
  expect(text().value).toBe('원래 위치의 댓글');
  rerender(rail('doc-1', second));
  expect(text().value).toBe('새 위치의 댓글');
});
it('restores replies by document and thread after a different thread is opened', () => {
  const { rerender } = render(rail('doc-1', null, 'one'));
  const reply = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: /답글/ });
  fireEvent.change(reply(), { target: { value: '첫 답글' } });
  rerender(rail('doc-1', null, 'two'));
  expect(reply().value).toBe('');
  fireEvent.change(reply(), { target: { value: '둘째 답글' } });
  rerender(rail('doc-2', null, 'two'));
  expect(reply().value).toBe('');
  rerender(rail('doc-1', null, 'one'));
  expect(reply().value).toBe('첫 답글');
  rerender(rail('doc-1', null, 'two'));
  expect(reply().value).toBe('둘째 답글');
});

it.each([
  ['new', 'read'],
  ['reply', 'read'],
  ['new', null],
  ['reply', null],
] as const)('keeps the %s draft keyboard-selectable after permission becomes %s', (kind, permission) => {
  const renderRail = (grant: 'comment' | 'read' | null) =>
    rail('doc-1', kind === 'new' ? range : null, kind === 'reply' ? 'one' : null, grant);
  const { rerender } = render(renderRail('comment'));
  const text = () =>
    screen.getByRole<HTMLTextAreaElement>('textbox', { name: kind === 'new' ? /댓글을 남기세요/ : /답글/ });
  fireEvent.change(text(), { target: { value: '복사할 초안' } });
  rerender(renderRail(permission));
  const draft = text();
  expect(draft.matches(':disabled')).toBe(false);
  expect(draft.readOnly).toBe(true);
  draft.focus();
  expect(document.activeElement).toBe(draft);
  draft.select();
  expect(draft.value.slice(draft.selectionStart, draft.selectionEnd)).toBe('복사할 초안');
  expect(
    screen.getByRole<HTMLButtonElement>('button', { name: kind === 'new' ? '댓글' : '답글' }).disabled,
  ).toBe(true);
  fireEvent.keyDown(draft, { key: 'Enter', ctrlKey: true });
  fireEvent.change(draft, { target: { value: '차단할 수정' } });
  expect(draft.value).toBe('복사할 초안');
  rerender(renderRail('comment'));
  expect(text().readOnly).toBe(false);
  expect(text().value).toBe('복사할 초안');
});

it('submits only the text written for the second range while keeping the first draft', async () => {
  const id = 'saved-comment';
  store.documents.set(id, doc({ id, blocks: [stored(paragraph('a', '반복과 반복'))] }));
  const second = { ...range, start: 4, end: 6 };
  const { rerender } = render(rail(id, range));
  const input = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: /댓글을 남기세요/ });
  fireEvent.change(input(), { target: { value: '계속 작성할 내용' } });
  rerender(rail(id, second));
  fireEvent.change(input(), { target: { value: '둘째 위치에 제출' } });
  fireEvent.click(screen.getByRole('button', { name: '댓글' }));
  await waitFor(() => expect(input().value).toBe(''));
  expect(store.threads.get(id)).toMatchObject([{ anchor: second, comments: [{ body: '둘째 위치에 제출' }] }]);
  rerender(rail(id, range));
  expect(input().value).toBe('계속 작성할 내용');
});

it('removes only the parked draft while two edits remain open in the same thread', () => {
  const { rerender } = render(rail('doc-1', null, 'two', 'comment', true));
  fireEvent.change(screen.getByRole('textbox', { name: /답글/ }), { target: { value: '따로 보관한 답글' } });
  rerender(rail('doc-1', null, 'one', 'comment', true));
  for (const button of screen.getAllByRole('button', { name: '수정' })) fireEvent.click(button);
  for (const id of ['edit-1', 'edit-2']) {
    fireEvent.change(screen.getByDisplayValue(`원문 ${id}`), { target: { value: `열린 수정 ${id}` } });
  }
  fireEvent.click(screen.getByText(/다른 위치에 작성 중인 댓글/));
  const parked = screen.getAllByRole<HTMLTextAreaElement>('textbox', { name: /보관한 댓글/ });
  expect(parked.map((input) => input.value)).toEqual(['따로 보관한 답글']);
  const remove = screen.getByRole('button', { name: /초안 삭제/ });
  const confirmation = vi.spyOn(window, 'confirm').mockReturnValue(false);
  fireEvent.click(remove);
  expect(screen.getByDisplayValue('따로 보관한 답글')).toBeDefined();
  confirmation.mockReturnValue(true);
  fireEvent.click(remove);
  expect(screen.queryByText(/다른 위치에 작성 중인 댓글/)).toBeNull();
  expect(screen.getByDisplayValue('열린 수정 edit-1')).toBeDefined();
  expect(screen.getByDisplayValue('열린 수정 edit-2')).toBeDefined();
  rerender(rail('doc-1', null, 'two', 'comment', true));
  expect(screen.getByRole<HTMLTextAreaElement>('textbox', { name: /답글/ }).value).toBe('');
});

it.each(['read', null] as const)(
  'keeps an edited comment available for keyboard copying after permission becomes %s',
  (permission) => {
    const { rerender } = render(rail('doc-1', null, 'one', 'comment', true));
    const [edit] = screen.getAllByRole('button', { name: '수정' });
    if (!edit) throw new Error('수정 동작이 없습니다.');
    fireEvent.click(edit);
    fireEvent.change(screen.getByRole('textbox', { name: '댓글 수정' }), {
      target: { value: '복사할 수정 내용' },
    });
    rerender(rail('doc-1', null, 'one', permission, true));
    const input = screen.getByRole<HTMLTextAreaElement>('textbox', { name: '댓글 수정' });
    expect(input.matches(':disabled')).toBe(false);
    expect(input.readOnly).toBe(true);
    input.focus();
    expect(document.activeElement).toBe(input);
    input.select();
    expect(input.value.slice(input.selectionStart, input.selectionEnd)).toBe('복사할 수정 내용');
    expect(screen.getByRole<HTMLButtonElement>('button', { name: '저장' }).disabled).toBe(true);
    expect(screen.getByRole<HTMLButtonElement>('button', { name: '수정' }).disabled).toBe(true);
    fireEvent.keyDown(input, { key: 'Enter', ctrlKey: true });
    fireEvent.change(input, { target: { value: '저장 금지' } });
    expect(input.value).toBe('복사할 수정 내용');
    expect(screen.queryByText(/다른 위치에 작성 중인 댓글/)).toBeNull();
    rerender(rail('doc-1', null, 'one', 'comment', true));
    expect(input.readOnly).toBe(false);
    expect(input.value).toBe('복사할 수정 내용');
  },
);
