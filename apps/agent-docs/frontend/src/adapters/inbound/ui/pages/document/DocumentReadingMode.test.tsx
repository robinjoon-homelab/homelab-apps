// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fakeServicesOf } from '../../../../../config/fakeServices';
import { ServicesProvider } from '../../../../../config/ServicesContext';
import type { Space } from '../../../../../domain/space/space';
import { document as docFixture, drawing, paragraph, stored } from '../../../../../test-support/fixtures';
import { MemoryStore } from '../../../../outbound/memory/shared/store';
import { AppShell } from '../../app/AppShell';
import { SessionProvider } from '../../app/SessionContext';
import { SpacePermissionsProvider } from '../../app/SpacePermissionsContext';
import { ToastProvider } from '../../common/Toast';
import { trackPointerInput } from '../../hooks/useTouchInput';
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

let stopTracking = (): void => undefined;

beforeEach(() => {
  stopTracking = trackPointerInput(window);
});

afterEach(() => {
  cleanup();
  stopTracking();
  vi.unstubAllGlobals();
  Reflect.deleteProperty(window.navigator, 'maxTouchPoints');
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

/** A touchscreen the browser admits to through navigator, whatever its media queries say. */
function emulateTouchPoints(count: number) {
  Object.defineProperty(window.navigator, 'maxTouchPoints', { value: count, configurable: true });
}

/** A press as the browser delivers it: pointerdown, pointerup, then the click. */
function press(element: Element, pointerType: 'touch' | 'mouse') {
  fireEvent.pointerDown(element, { pointerType });
  fireEvent.pointerUp(element, { pointerType });
  fireEvent.click(element);
}

/** Opens the child document `설치` from `안내서` with the given pointer, the way a reader follows a link. */
async function openChildWith(pointerType: 'touch' | 'mouse'): Promise<HTMLElement> {
  await body('안내 본문');
  const children = within(await screen.findByRole('region', { name: '하위 문서' }));
  press(await children.findByRole('link', { name: '설치' }), pointerType);
  return body('설치 본문');
}

function setup({
  permission = 'edit',
  entry = '/s/team/d/guide',
  guideBlocks = [stored(paragraph('p1', '안내 본문'))],
}: {
  permission?: 'edit' | 'read';
  entry?: string | { pathname: string; state: unknown };
  guideBlocks?: ReturnType<typeof stored>[];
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
      blocks: guideBlocks,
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

describe('미디어 쿼리가 마우스 화면이라고 알리는 삼성 터치 화면', () => {
  it('손가락으로 연 기존 문서는 읽기 상태와 연필로 연다', async () => {
    emulateScreen();
    setup();

    const editor = await openChildWith('touch');

    expect(editor.getAttribute('contenteditable')).toBe('false');
    await waitFor(() => expect(floatingEdit()).not.toBeNull());
    expect(headerModeButton()).toBeNull();
  });

  it('좁은 화면에서 연필로 편집을 시작하면 상단 바에 완료를 두고 헤더 버튼은 숨긴다', async () => {
    emulateScreen(NARROW);
    setup();
    const editor = await openChildWith('touch');
    await waitFor(() => expect(floatingEdit()).not.toBeNull());

    press(floatingEdit() as HTMLElement, 'touch');

    expect(editor.getAttribute('contenteditable')).toBe('true');
    expect(document.activeElement).toBe(editor);
    expect(barDone()?.textContent).toBe('완료');
    expect(headerModeButton()).toBeNull();
  });
});

describe('마우스로 연 문서', () => {
  it('데스크톱은 그대로 편집 상태로 열고 헤더의 편집 마치기를 둔다', async () => {
    emulateScreen();
    setup();

    const editor = await openChildWith('mouse');

    expect(editor.getAttribute('contenteditable')).toBe('true');
    expect(floatingEdit()).toBeNull();
    expect(headerModeButton()?.textContent).toBe('편집 마치기');
    expect(screen.queryByRole('button', { name: '완료' })).toBeNull();
  });

  it('터치 화면이라고 알리는 태블릿도 마우스로 열면 데스크톱처럼 편집 상태와 헤더 버튼으로 연다', async () => {
    emulateScreen(TOUCH, NARROW);
    setup();

    const editor = await openChildWith('mouse');

    expect(editor.getAttribute('contenteditable')).toBe('true');
    await waitFor(() => expect(headerModeButton()?.textContent).toBe('편집 마치기'));
    expect(floatingEdit()).toBeNull();
    expect(barDone()).toBeNull();
  });
});

describe('주소로 열어 화면만으로 고른 상태의 첫 누름 보정', () => {
  it('편집 상태로 연 넓은 삼성 태블릿은 본문의 첫 터치가 초점을 받기 전에 읽기 상태로 바꾼다', async () => {
    emulateScreen();
    emulateTouchPoints(10);
    setup();
    const editor = await body('안내 본문');
    expect(editor.getAttribute('contenteditable')).toBe('true');

    fireEvent.pointerDown(screen.getByText('안내 본문'), { pointerType: 'touch' });

    // No waiting: the browser focuses the body right after this press, and only an editable body takes the keyboard.
    expect(editor.getAttribute('contenteditable')).toBe('false');
    fireEvent.pointerUp(screen.getByText('안내 본문'), { pointerType: 'touch' });
    fireEvent.click(screen.getByText('안내 본문'));
    await waitFor(() => expect(floatingEdit()).not.toBeNull());
    expect(headerModeButton()).toBeNull();
  });

  it('본문 밖 컨트롤의 탭은 그대로 두고, 그 뒤 본문의 첫 터치에서 읽기 상태로 바꾼다', async () => {
    emulateScreen();
    emulateTouchPoints(10);
    setup();
    const editor = await body('안내 본문');

    press(screen.getByRole('button', { name: '하위 문서 추가' }), 'touch');

    expect(await screen.findByRole('dialog', { name: '새 문서' })).not.toBeNull();
    expect(editor.getAttribute('contenteditable')).toBe('true');
    fireEvent.click(
      within(screen.getByRole('dialog', { name: '새 문서' })).getByRole('button', { name: '취소' }),
    );

    press(screen.getByText('안내 본문'), 'touch');

    expect(editor.getAttribute('contenteditable')).toBe('false');
  });

  it('본문 안 컨트롤인 손그림 대체 텍스트 칸의 첫 터치는 가로채지 않는다', async () => {
    emulateScreen();
    emulateTouchPoints(10);
    setup({ guideBlocks: [stored(paragraph('p1', '안내 본문')), stored(drawing('d1'))] });
    const editor = await body('안내 본문');
    const alt = await screen.findByLabelText('대체 텍스트');

    press(alt, 'touch');

    expect(editor.getAttribute('contenteditable')).toBe('true');
    expect(screen.getByLabelText('대체 텍스트')).toBe(alt);
    press(screen.getByText('안내 본문'), 'touch');
    expect(editor.getAttribute('contenteditable')).toBe('false');
  });

  it('헤더의 편집 마치기를 손가락으로 눌러도 가로채지 않고 그 버튼의 저장 확인을 거친다', async () => {
    emulateScreen();
    emulateTouchPoints(10);
    setup();
    const editor = await body('안내 본문');

    press(headerModeButton() as HTMLElement, 'touch');

    expect(headerModeButton()?.textContent).toBe('저장 확인 중…');
    await waitFor(() => expect(editor.getAttribute('contenteditable')).toBe('false'));
    await waitFor(() => expect(floatingEdit()).not.toBeNull());
  });

  it('첫 누름으로 정해진 뒤에는 본문을 다시 눌러도 상태를 바꾸지 않는다', async () => {
    emulateScreen();
    emulateTouchPoints(10);
    setup();
    const editor = await body('안내 본문');

    press(screen.getByText('안내 본문'), 'mouse');
    expect(editor.getAttribute('contenteditable')).toBe('true');
    press(screen.getByText('안내 본문'), 'touch');

    expect(editor.getAttribute('contenteditable')).toBe('true');
  });

  it('읽기 상태로 연 좁은 터치스크린 노트북 창은 본문의 첫 마우스 누름에서 편집 상태로 바꾼다', async () => {
    emulateScreen(NARROW);
    emulateTouchPoints(10);
    setup();
    const editor = await body('안내 본문');
    expect(editor.getAttribute('contenteditable')).toBe('false');
    expect(floatingEdit()).not.toBeNull();

    fireEvent.pointerDown(screen.getByText('안내 본문'), { pointerType: 'mouse' });

    // Editable before mousedown, so the same click places the caret where it lands.
    expect(editor.getAttribute('contenteditable')).toBe('true');
    fireEvent.pointerUp(screen.getByText('안내 본문'), { pointerType: 'mouse' });
    fireEvent.click(screen.getByText('안내 본문'));
    await waitFor(() => expect(headerModeButton()?.textContent).toBe('편집 마치기'));
    expect(floatingEdit()).toBeNull();
    expect(barDone()).toBeNull();
  });
});

describe('마우스와 손가락을 함께 쓰는 터치스크린 노트북', () => {
  it('마우스로 읽기 상태가 된 뒤 헤더의 본문 편집을 손가락으로 누르면 버튼이 연필로 바뀌기 전에 그 탭이 편집을 시작한다', async () => {
    emulateScreen();
    emulateTouchPoints(10);
    setup();
    const editor = await openChildWith('mouse');
    press(headerModeButton() as HTMLElement, 'mouse');
    await waitFor(() => expect(headerModeButton()?.textContent).toBe('본문 편집'));

    press(headerModeButton() as HTMLElement, 'touch');

    expect(editor.getAttribute('contenteditable')).toBe('true');
    await waitFor(() => expect(headerModeButton()?.textContent).toBe('편집 마치기'));
  });
});
