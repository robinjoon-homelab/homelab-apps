// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, expect, it } from 'vitest';
import { fakeServicesOf } from '../../../../../config/fakeServices';
import { ServicesProvider } from '../../../../../config/ServicesContext';
import { seededStore } from '../../../../outbound/memory/shared/seed';
import { SessionProvider } from '../../app/SessionContext';
import { ToastProvider } from '../../common/Toast';
import { ConnectionApprovalPage } from '../oauth/ConnectionApprovalPage';
import { AgentConnectionsPage } from './AgentConnectionsPage';

afterEach(cleanup);

if (typeof HTMLDialogElement.prototype.showModal !== 'function') {
  HTMLDialogElement.prototype.showModal = function showModal() {
    this.setAttribute('open', '');
  };
  HTMLDialogElement.prototype.close = function close() {
    this.removeAttribute('open');
  };
}

function show(mode: 'settings' | 'existing' | 'new') {
  const store = seededStore();
  const template = store.connections[0];
  const request = store.oauthRequests.get('demo');
  if (!template || !request) throw new Error('연결 예제가 필요합니다');
  const claude = request.client.id;
  store.accounts = [
    {
      id: 'a',
      name: 'Claude',
      clients: [claude],
      spaces: { 'space-agent': 'edit' },
      manageGlobalLibrary: false,
    },
    {
      id: 'b',
      name: 'Codex',
      clients: ['adc_x', 'adc_y'],
      spaces: { 'space-agent': 'comment' },
      manageGlobalLibrary: true,
    },
  ];
  store.connections = [claude, claude, 'adc_x', 'adc_y'].map((clientId, i) => ({
    ...template,
    clientId,
    id: String(i),
    name: i < 2 ? 'Claude' : 'Codex',
  }));
  if (mode === 'new')
    store.oauthRequests.set('demo', {
      ...request,
      client: { id: 'adc_new', kind: 'registered', name: 'Claude', host: null },
    });
  render(
    <MemoryRouter initialEntries={['/oauth/authorize?request=demo']}>
      <ServicesProvider services={fakeServicesOf(store, 'UTC')}>
        <SessionProvider session={{ me: store.me, inboxVersion: 0, refreshInbox: () => {} }}>
          <ToastProvider>
            {mode === 'settings' ? <AgentConnectionsPage /> : <ConnectionApprovalPage />}
          </ToastProvider>
        </SessionProvider>
      </ServicesProvider>
    </MemoryRouter>,
  );
  return store;
}

it('manages Claude and Codex as two accounts while keeping four separate session controls', async () => {
  const store = show('settings');
  const edit = await screen.findAllByRole('button', { name: '계정 권한 변경' });
  expect(edit).toHaveLength(2);
  expect(screen.queryByRole('combobox')).toBeNull();
  expect(await screen.findAllByRole('button', { name: '연결 취소' })).toHaveLength(4);
  if (!edit[0]) throw new Error('계정 권한 설정을 찾을 수 없습니다');
  fireEvent.click(edit[0]);
  const select = await screen.findByRole('combobox', { name: /Agent Docs/ });
  fireEvent.change(select, { target: { value: 'read' } });
  fireEvent.click(screen.getByRole('button', { name: '저장' }));
  await waitFor(() => expect(store.accounts[0]?.spaces['space-agent']).toBe('read'));
  expect(store.accounts[1]?.spaces['space-agent']).toBe('comment');
  expect(store.accounts[1]?.manageGlobalLibrary).toBe(true);
  expect(store.connections).toHaveLength(4);
});

it('shows existing grants without a session scope picker', async () => {
  show('existing');
  expect(await screen.findByText(/Claude · 모든 세션/)).toBeDefined();
  expect(screen.queryByRole('combobox')).toBeNull();
  expect(screen.getByText(/Agent Docs · 편집/)).toBeDefined();
});

it('does not match a dynamic registration by name and shows the explicitly selected account', async () => {
  show('new');
  const picker = await screen.findByRole('combobox', { name: /에이전트 계정/ });
  expect((picker as HTMLSelectElement).value).toBe('');
  fireEvent.change(picker, { target: { value: 'b' } });
  expect(screen.getByText(/Codex · 모든 세션/)).toBeDefined();
  expect(screen.getByText(/Agent Docs · 댓글/)).toBeDefined();
  expect(screen.queryByRole('combobox', { name: /Agent Docs/ })).toBeNull();
});
