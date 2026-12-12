// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, expect, it } from 'vitest';
import { fakeServicesOf } from '../../../../../config/fakeServices';
import { ServicesProvider } from '../../../../../config/ServicesContext';
import type { Anchor } from '../../../../../domain/thread/thread';
import { document as doc, paragraph, stored, thread } from '../../../../../test-support/fixtures';
import { MemoryStore } from '../../../../outbound/memory/shared/store';
import { SessionProvider } from '../../app/SessionContext';
import { DocumentPermissionContext } from './DocumentPermissionContext';
import { CommentRail } from './CommentRail';

afterEach(cleanup);

const me = { userId: 'u', login: 'robin', name: 'Robin', avatarUrl: '', owner: true };
const store = new MemoryStore(me);
const services = fakeServicesOf(store, 'UTC');

function rail(
  documentId: string,
  pending: Anchor | null,
  activeThreadId: string | null = null,
  permission: 'comment' | 'read' | null = 'comment',
) {
  return (
    <MemoryRouter>
      <ServicesProvider services={services}>
        <SessionProvider session={{ me, inboxVersion: 0, refreshInbox: () => undefined }}>
          <DocumentPermissionContext value={permission}>
            <CommentRail
              documentId={documentId}
              threads={['one', 'two'].map((id) => thread({ id, documentId }))}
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
