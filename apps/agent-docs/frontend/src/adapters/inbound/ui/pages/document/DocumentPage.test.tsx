// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, expect, it } from 'vitest';
import { createEditorSession } from '../../../../../application/document/editorSession';
import type { DocumentGateway } from '../../../../../application/document/ports/DocumentGateway';
import { ApiError, PathTakenError } from '../../../../../application/shared/ports/errors';
import { fakeServicesOf } from '../../../../../config/fakeServices';
import { ServicesProvider } from '../../../../../config/ServicesContext';
import type { AgentDocument } from '../../../../../domain/document/document';
import {
  MemoryDocumentGateway,
  simulateAgentEdit,
} from '../../../../outbound/memory/document/MemoryDocumentGateway';
import { SIGN_IN } from '../../../../outbound/memory/shared/designSeed';
import { seededStore } from '../../../../outbound/memory/shared/seed';
import type { MemoryStore } from '../../../../outbound/memory/shared/store';
import { AppShell } from '../../app/AppShell';
import { SessionProvider } from '../../app/SessionContext';
import { SpacePermissionsProvider } from '../../app/SpacePermissionsContext';
import { ToastProvider } from '../../common/Toast';
import { HomePage } from '../home/HomePage';
import documentStyles from './document.css?raw';
import { DocumentPage } from './DocumentPage';
import { DocumentRedirect } from './DocumentRedirect';
import flowStyles from './flow.css?raw';

if (typeof HTMLDialogElement.prototype.showModal !== 'function') {
  HTMLDialogElement.prototype.showModal = function showModal() {
    this.open = true;
  };
}

afterEach(() => {
  cleanup();
  document.head.replaceChildren();
});

/** Vitest drops the styles a component imports; a rule that hides a panel shows only with the real sheets. */
function applyDocumentStyles() {
  expect(flowStyles).toContain('.is-flow');
  for (const sheet of [documentStyles, flowStyles]) {
    const style = document.createElement('style');
    style.textContent = sheet;
    document.head.append(style);
  }
}

function open(store: MemoryStore, url = '/s/agent-docs/d/doc-sign-in', gateway?: DocumentGateway) {
  const base = fakeServicesOf(store);
  const services = gateway
    ? { ...base, openEditor: (opened: AgentDocument) => createEditorSession(gateway, base.clock, opened) }
    : base;
  render(
    <MemoryRouter initialEntries={[url]}>
      <ServicesProvider services={services}>
        <SessionProvider session={{ me: store.me, inboxVersion: 0, refreshInbox: () => undefined }}>
          <SpacePermissionsProvider>
            <ToastProvider>
              <Routes>
                <Route element={<AppShell />}>
                  <Route index element={<HomePage navigation={services.navigation} />} />
                  <Route path="/d/:docId" element={<DocumentRedirect />} />
                  <Route path="/s/:space/d/:docId" element={<DocumentPage />} />
                </Route>
              </Routes>
            </ToastProvider>
          </SpacePermissionsProvider>
        </SessionProvider>
      </ServicesProvider>
    </MemoryRouter>,
  );
}

function description(store: MemoryStore, blockId: string): unknown {
  const block = store.document('doc-sign-in').blocks.find(({ id }) => id === blockId);
  return block?.type === 'flowDesign' ? block.design.description : undefined;
}

/** Another writer changes both screens right before this tab sends its own edit of the first one. */
async function editIntoConflict(store: MemoryStore) {
  fireEvent.click(await screen.findByRole('button', { name: '편집' }));
  simulateAgentEdit(store, 'doc-sign-in', SIGN_IN.screen, '에이전트의 로그인 설명');
  simulateAgentEdit(store, 'doc-sign-in', SIGN_IN.invited, '에이전트의 완료 설명');
  fireEvent.change(screen.getByLabelText(/^화면 설명/), { target: { value: '내 로그인 설명' } });
  return within(await screen.findByRole('alert', { name: '저장 충돌' }));
}

it.each([
  ['내 버전', '내 로그인 설명'],
  ['현재 저장된 버전', '에이전트의 로그인 설명'],
])('같은 화면을 고친 충돌에서 %s을 고르면 그 내용과 상대의 다른 변경을 함께 저장한다', async (side, kept) => {
  applyDocumentStyles();
  const store = seededStore();
  open(store);
  const panel = await editIntoConflict(store);

  const alert = screen.getByRole('alert', { name: '저장 충돌' });
  expect(getComputedStyle(alert).display).not.toBe('none');
  expect(screen.getByRole('status', { name: '저장 상태' }).textContent).toBe('충돌');
  expect(description(store, SIGN_IN.screen)).toBe('에이전트의 로그인 설명');
  const save = panel.getByRole<HTMLButtonElement>('button', { name: '선택대로 저장' });
  expect(save.disabled).toBe(true);
  expect(panel.getByText(/내 로그인 설명/).tagName).toBe('PRE');
  expect(panel.getByText(/에이전트의 로그인 설명/).tagName).toBe('PRE');

  fireEvent.click(panel.getByRole('radio', { name: new RegExp(`^${side}`) }));
  fireEvent.click(save);

  await screen.findByText('선택한 내용으로 저장했습니다');
  expect(screen.queryByRole('alert', { name: '저장 충돌' })).toBeNull();
  expect(description(store, SIGN_IN.screen)).toBe(kept);
  expect(description(store, SIGN_IN.invited)).toBe('에이전트의 완료 설명');
  await waitFor(() => expect(screen.getByLabelText<HTMLTextAreaElement>(/^화면 설명/).value).toBe(kept));
});

it('읽기 권한에서도 문서 상단에서 즐겨찾기를 넣고 빼며 홈 목록에 반영한다', async () => {
  applyDocumentStyles();
  const store = seededStore();
  store.me = { ...store.me, owner: false };
  store.spaces = store.spaces.map((space) => ({ ...space, permission: 'read' }));
  open(store);
  const add = await screen.findByRole<HTMLButtonElement>('button', { name: '즐겨찾기' });
  expect(add.closest('header')?.classList.contains('doc-header')).toBe(true);
  await waitFor(() => expect(add.disabled).toBe(false));
  fireEvent.click(add);
  await screen.findByRole('button', { name: '즐겨찾기 해제' });

  const favorites = async () => {
    fireEvent.click(screen.getByRole('link', { name: '홈' }));
    return within(await screen.findByRole('region', { name: '즐겨찾기' }));
  };
  fireEvent.click(await (await favorites()).findByRole('link', { name: /로그인 화면 흐름/ }));
  fireEvent.click(await screen.findByRole('button', { name: '즐겨찾기 해제' }));
  const removed = await screen.findByRole<HTMLButtonElement>('button', { name: '즐겨찾기' });
  await waitFor(() => expect(removed.disabled).toBe(false));
  expect(await (await favorites()).findByText('즐겨찾기가 없습니다.')).toBeDefined();
});

it('제목을 고친 직후 떠나도 제목을 저장한 뒤 리비전을 확정한다', async () => {
  const store = seededStore();
  open(store);
  const { revision } = store.document('doc-sign-in');
  const title = await screen.findByRole('textbox', { name: '제목' });
  fireEvent.change(title, { target: { value: '떠나기 직전 제목' } });
  fireEvent.click(screen.getByRole('link', { name: '홈' }));
  await screen.findByRole('heading', { level: 1, name: '홈' });

  await waitFor(() => expect(store.document('doc-sign-in').revision).toBe(revision + 1));
  expect(store.document('doc-sign-in').title).toBe('떠나기 직전 제목');
});

it('겹친 경로를 고르지 못한 뒤 본문 저장이 실패해도 다시 저장하면 본문을 저장한다', async () => {
  const store = seededStore();
  const gateway = new MemoryDocumentGateway(store);
  const save = gateway.saveContent.bind(gateway);
  let offline = true;
  gateway.patch = (_id, _version, patch) => Promise.reject(new PathTakenError(patch.path ?? ''));
  gateway.saveContent = (...request) =>
    offline ? Promise.reject(new ApiError('network', 0, 'offline')) : save(...request);
  open(store, undefined, gateway);
  fireEvent.click(await screen.findByRole('button', { name: '편집' }));
  fireEvent.click(screen.getByRole('button', { name: '문서 메뉴' }));
  fireEvent.click(screen.getByRole('menuitem', { name: '경로 바꾸기' }));
  fireEvent.change(screen.getByLabelText('경로'), { target: { value: 'notes' } });
  fireEvent.click(screen.getByRole('button', { name: '바꾸기' }));
  await screen.findByText(/‘notes’ 경로에 이미 다른 문서가 있어/);

  fireEvent.change(screen.getByLabelText(/^화면 설명/), { target: { value: '끊긴 동안 고친 설명' } });
  await screen.findByText(/서버에 연결할 수 없습니다/);
  offline = false;
  fireEvent.click(screen.getByRole('button', { name: '다시 저장' }));
  await screen.findByText('저장했습니다');
  expect(description(store, SIGN_IN.screen)).toBe('끊긴 동안 고친 설명');
});
