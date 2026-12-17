// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { fakeServicesOf } from '../../../../../config/fakeServices';
import { ServicesProvider } from '../../../../../config/ServicesContext';
import type { Space } from '../../../../../domain/space/space';
import { document as docFixture, paragraph, stored } from '../../../../../test-support/fixtures';
import { MemoryStore } from '../../../../outbound/memory/shared/store';
import { AppShell } from '../../app/AppShell';
import { SessionProvider } from '../../app/SessionContext';
import { SpacePermissionsProvider } from '../../app/SpacePermissionsContext';
import { ToastProvider } from '../../common/Toast';
import { DocumentPage } from './DocumentPage';

if (typeof HTMLDialogElement.prototype.showModal !== 'function') {
  HTMLDialogElement.prototype.showModal = function showModal() {
    this.setAttribute('open', '');
  };
}
if (typeof HTMLDialogElement.prototype.close !== 'function') {
  HTMLDialogElement.prototype.close = function close() {
    this.removeAttribute('open');
  };
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

const team: Space = {
  id: 'space-1',
  slug: 'team',
  name: '팀 문서',
  description: '',
  links: [],
  createdAt: '2026-01-01T00:00:00Z',
  archivedAt: null,
  lastActivityAt: null,
  documentCount: 2,
  permission: 'edit',
};

const TOUCH = '(hover: none) and (pointer: coarse)';
const NARROW = '(max-width: 1023px)';

/** Stubs the media queries the app asks; every query not listed stays false (no wide layout). */
function emulateScreen(...matching: string[]) {
  vi.stubGlobal('matchMedia', (query: string) =>
    Object.assign(new EventTarget(), { media: query, matches: matching.includes(query) }),
  );
}

function setup({
  permission = 'edit',
  entry = '/s/team/d/guide',
}: {
  permission?: 'edit' | 'read';
  entry?: string | { pathname: string; state: unknown };
} = {}) {
  const me = { userId: 'editor', login: 'editor', name: 'Editor', avatarUrl: '', owner: false };
  const store = new MemoryStore(me);
  store.spaces = [{ ...team, permission }];
  const space = { ...team, permission };
  store.documents.set(
    'guide',
    docFixture({
      id: 'guide',
      space,
      permission,
      path: 'guide',
      title: '안내서',
      blocks: [stored(paragraph('p1', '안내 본문'))],
    }),
  );
  store.documents.set(
    'setup',
    docFixture({
      id: 'setup',
      space,
      permission,
      path: 'guide/setup',
      title: '설치',
      blocks: [stored(paragraph('p2', '설치 본문'))],
    }),
  );
  render(
    <MemoryRouter initialEntries={[entry]}>
      <ServicesProvider services={fakeServicesOf(store, 'UTC')}>
        <SessionProvider session={{ me, inboxVersion: 0, refreshInbox: () => undefined }}>
          <SpacePermissionsProvider>
            <ToastProvider>
              <Routes>
                <Route element={<AppShell />}>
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

async function body(text: string): Promise<HTMLElement> {
  await screen.findByText(text);
  return screen.getByLabelText('문서 본문');
}

/** The pencil floats outside the document header, where the existing body mode button sits. */
function floatingEdit(): HTMLElement | null {
  return (
    screen
      .queryAllByRole('button', { name: '본문 편집' })
      .find((button) => button.closest('.doc-header') === null) ?? null
  );
}

function headerModeButton(): HTMLElement | null {
  const header = document.querySelector<HTMLElement>('.doc-header');
  if (header === null) return null;
  return within(header).queryByRole('button', { name: /본문 편집|편집 마치기|저장 확인 중/ });
}

/** The 완료 button the sticky top bar shows while a touch screen edits the body. */
function barDone(): HTMLElement | null {
  const bar = document.querySelector<HTMLElement>('.mobile-bar');
  if (bar === null) return null;
  return within(bar).queryByRole('button', { name: /완료|저장 확인 중/ });
}

describe('터치 좁은 화면의 문서 읽기 모드', () => {
  it('기존 문서는 읽기 상태로 열고 떠 있는 연필을 누르면 같은 탭에서 편집 상태와 본문 초점을 준다', async () => {
    emulateScreen(TOUCH, NARROW);
    setup();

    const editor = await body('안내 본문');
    expect(editor.getAttribute('contenteditable')).toBe('false');
    expect(editor.getAttribute('aria-readonly')).toBe('true');
    const pencil = floatingEdit();
    expect(pencil).not.toBeNull();
    expect(barDone()).toBeNull();

    fireEvent.click(pencil as HTMLElement);

    // No waiting: iOS raises the keyboard only for a focus made inside the tap itself.
    expect(editor.getAttribute('contenteditable')).toBe('true');
    expect(editor.getAttribute('aria-readonly')).toBe('false');
    expect(document.activeElement).toBe(editor);
    expect(floatingEdit()).toBeNull();
  });

  it('헤더에는 본문 편집도 편집 마치기도 두지 않고 진입은 연필, 종료는 상단 바 완료 하나씩만 둔다', async () => {
    emulateScreen(TOUCH, NARROW);
    setup();
    await body('안내 본문');
    expect(headerModeButton()).toBeNull();
    expect(screen.getAllByRole('button', { name: '본문 편집' })).toHaveLength(1);

    fireEvent.click(floatingEdit() as HTMLElement);

    expect(headerModeButton()).toBeNull();
    expect(screen.queryByRole('button', { name: '편집 마치기' })).toBeNull();
    expect(screen.getAllByRole('button', { name: '완료' })).toHaveLength(1);
    expect(barDone()).not.toBeNull();
  });

  it('상단 바의 완료는 저장을 확인하는 동안 비활성이고 확인이 끝나면 읽기 상태와 연필로 돌아간다', async () => {
    emulateScreen(TOUCH, NARROW);
    setup();
    const editor = await body('안내 본문');
    fireEvent.click(floatingEdit() as HTMLElement);

    fireEvent.click(barDone() as HTMLElement);

    const checking = barDone() as HTMLButtonElement;
    expect(checking.textContent).toBe('저장 확인 중…');
    expect(checking.disabled).toBe(true);
    await waitFor(() => expect(editor.getAttribute('contenteditable')).toBe('false'));
    expect(barDone()).toBeNull();
    expect(floatingEdit()).not.toBeNull();
    expect(headerModeButton()).toBeNull();
  });

  it('다른 문서로 옮기면 다시 읽기 상태로 시작한다', async () => {
    emulateScreen(TOUCH, NARROW);
    setup();
    await body('안내 본문');
    fireEvent.click(floatingEdit() as HTMLElement);
    expect(screen.getByLabelText('문서 본문').getAttribute('contenteditable')).toBe('true');

    const children = within(await screen.findByRole('region', { name: '하위 문서' }));
    fireEvent.click(await children.findByRole('link', { name: '설치' }));

    const editor = await body('설치 본문');
    expect(editor.getAttribute('contenteditable')).toBe('false');
    expect(floatingEdit()).not.toBeNull();
    expect(barDone()).toBeNull();
  });

  it('새로 만든 문서는 터치 화면에서도 편집 상태로 열고 연필 대신 상단 바 완료를 둔다', async () => {
    emulateScreen(TOUCH, NARROW);
    setup();
    await body('안내 본문');

    const children = within(await screen.findByRole('region', { name: '하위 문서' }));
    fireEvent.click(children.getByRole('button', { name: '하위 문서 추가' }));
    const dialog = within(await screen.findByRole('dialog', { name: '새 문서' }));
    fireEvent.change(dialog.getByLabelText('제목'), { target: { value: '출시 기록' } });
    fireEvent.click(dialog.getByRole('button', { name: '문서 만들기' }));

    await waitFor(() => expect(screen.queryByText('안내 본문')).toBeNull());
    await waitFor(() =>
      expect(screen.getByLabelText('문서 본문').getAttribute('contenteditable')).toBe('true'),
    );
    expect(floatingEdit()).toBeNull();
    expect(barDone()).not.toBeNull();
    expect(headerModeButton()).toBeNull();
  });

  it('읽기 권한만 있으면 연필도 완료도 두지 않는다', async () => {
    emulateScreen(TOUCH, NARROW);
    setup({ permission: 'read' });

    const editor = await body('안내 본문');
    expect(editor.getAttribute('contenteditable')).toBe('false');
    expect(screen.queryByRole('button', { name: '본문 편집' })).toBeNull();
    expect(barDone()).toBeNull();
  });
});

describe('상단 바가 없는 넓은 터치 화면', () => {
  it('연필로 편집을 시작하고 헤더의 편집 마치기로 끝낸다', async () => {
    emulateScreen(TOUCH);
    setup();
    const editor = await body('안내 본문');
    expect(document.querySelector('.mobile-bar')).toBeNull();
    expect(screen.getAllByRole('button', { name: '본문 편집' })).toHaveLength(1);

    fireEvent.click(floatingEdit() as HTMLElement);

    expect(editor.getAttribute('contenteditable')).toBe('true');
    expect(screen.queryByRole('button', { name: '완료' })).toBeNull();
    const finish = headerModeButton() as HTMLElement;
    expect(finish.textContent).toBe('편집 마치기');

    fireEvent.click(finish);

    await waitFor(() => expect(editor.getAttribute('contenteditable')).toBe('false'));
    expect(floatingEdit()).not.toBeNull();
  });
});

describe('정밀 포인터 화면', () => {
  it('기존 문서를 편집 상태로 열고 연필과 상단 바 완료를 두지 않는다', async () => {
    emulateScreen();
    setup();

    const editor = await body('안내 본문');
    expect(editor.getAttribute('contenteditable')).toBe('true');
    expect(screen.queryByRole('button', { name: '본문 편집' })).toBeNull();
    expect(headerModeButton()?.textContent).toBe('편집 마치기');
    expect(screen.queryByRole('button', { name: '완료' })).toBeNull();
  });

  it('좁은 창에서도 상단 바에 완료를 두지 않고 헤더 버튼을 그대로 둔다', async () => {
    emulateScreen(NARROW);
    setup();

    const editor = await body('안내 본문');
    expect(editor.getAttribute('contenteditable')).toBe('true');
    expect(document.querySelector('.mobile-bar')).not.toBeNull();
    expect(barDone()).toBeNull();
    expect(headerModeButton()?.textContent).toBe('편집 마치기');
  });
});
