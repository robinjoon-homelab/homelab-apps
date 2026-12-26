// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, expect, it, vi } from 'vitest';
import { DocumentEditorSession } from '../../../../../application/document/editorSession';
import type { DocumentGateway } from '../../../../../application/document/ports/DocumentGateway';
import { ApiError } from '../../../../../application/shared/ports/errors';
import { fakeServicesOf } from '../../../../../config/fakeServices';
import { ServicesProvider } from '../../../../../config/ServicesContext';
import type { Block } from '../../../../../domain/document/block';
import { withoutHash } from '../../../../../domain/document/block';
import { stored } from '../../../../../test-support/fixtures';
import { SIGN_IN } from '../../../../outbound/memory/shared/designSeed';
import { seededStore } from '../../../../outbound/memory/shared/seed';
import { AppShell } from '../../app/AppShell';
import { SessionProvider } from '../../app/SessionContext';
import { SpacePermissionsProvider } from '../../app/SpacePermissionsContext';
import { ToastProvider } from '../../common/Toast';
import { DocumentPage } from './DocumentPage';

let observer: MutationObserver | undefined;
afterEach(() => {
  observer?.disconnect();
  cleanup();
  vi.useRealTimers();
});

const FIRST = 'a8531642-891a-4952-a8c8-daed77c13b55';
const SECOND = 'b8531642-891a-4952-a8c8-daed77c13b66';
const src = (id: string) => `/api/documents/doc-sign-in/assets/${id}/content`;

type Settled = Error | { theirs: readonly Block[] };
type Held = { blocks: readonly Block[]; settle: (answer?: Settled) => Promise<void> };

/** 그림 하나가 든 화면이다. 요소를 고르는 주소는 DRAWN이다. */
const DRAWN = '?flowScreen=signinscr1&flowOwner=signinscr1&flowElement=picture';
function withPicture(blocks: readonly Block[], asset: string): Block[] {
  return blocks.map((block) =>
    block.type === 'flowDesign' && block.id === SIGN_IN.screen
      ? {
          ...block,
          design: {
            ...block.design,
            root: {
              kind: 'box',
              id: 'canvas',
              layout: { mode: 'free' },
              children: [{ kind: 'image', id: 'picture', name: '그림', asset, alt: '그림', fit: 'contain' }],
            },
          },
        }
      : block,
  );
}

/**
 * 저장을 하나씩 붙잡아 두는 서버다. 지금 저장된 본문과 확정된 리비전이 참조하지 않는 첨부는 진짜 서버처럼 주지 않는다.
 * `picture`를 넘기면 그 그림이 확정된 문서를 연다.
 */
async function open(picture?: string) {
  const store = seededStore();
  let doc = store.document('doc-sign-in');
  if (picture !== undefined) {
    doc = { ...doc, blocks: withPicture(doc.blocks.map(withoutHash), picture).map((block) => stored(block)) };
    store.documents.set(doc.id, doc);
  }
  const confirmed = JSON.stringify(doc.blocks);
  const services = fakeServicesOf(store);
  const saves: Held[] = [];
  const refused: string[] = [];
  const gateway: Partial<DocumentGateway> = {
    get: () => Promise.resolve(doc),
    saveContent: (_id, _version, blocks) =>
      new Promise((resolve, reject) => {
        saves.push({
          blocks,
          settle: (answer) =>
            act(async () => {
              if (answer instanceof Error) reject(answer);
              else {
                const next = answer?.theirs ?? blocks;
                doc = { ...doc, version: doc.version + 1, blocks: next.map((block) => stored(block)) };
                if (answer) resolve({ kind: 'conflict', currentVersion: doc.version, currentDocument: doc });
                else
                  resolve({
                    kind: 'saved',
                    version: doc.version,
                    revision: doc.revision,
                    blocks: doc.blocks,
                  });
              }
              await new Promise((done) => setTimeout(done));
            }),
        });
      }),
  };
  const uploads = [FIRST, SECOND].filter((id) => id !== picture);
  let session: DocumentEditorSession | undefined;
  observer = new MutationObserver(() => {
    const served = confirmed + JSON.stringify(doc.blocks);
    for (const id of drawn()) if (!served.includes(id)) refused.push(id);
  });
  observer.observe(document.body, { subtree: true, childList: true, attributes: true });
  render(
    <MemoryRouter initialEntries={['/s/agent-docs/d/doc-sign-in' + (picture ? DRAWN : '')]}>
      <ServicesProvider
        services={{
          ...services,
          openEditor: (opened) =>
            (session = new DocumentEditorSession(gateway as DocumentGateway, services.clock, opened)),
          assets: {
            upload: (_space, file) =>
              Promise.resolve({
                ok: true,
                value: {
                  id: uploads.shift() ?? '',
                  mediaType: file.type,
                  size: file.size,
                  fileName: file.name,
                  contentUrl: '',
                },
              }),
            contentUrl: (id, documentId) => `/api/documents/${documentId ?? ''}/assets/${id}/content`,
          },
        }}
      >
        <SessionProvider session={{ me: store.me, inboxVersion: 0, refreshInbox: () => undefined }}>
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
  fireEvent.click(await screen.findByRole('button', { name: '편집' }));
  if (picture === undefined) {
    const palette = within(screen.getByRole('complementary', { name: '요소 추가' }));
    fireEvent.click(palette.getByRole('button', { name: '이미지 자리' }));
    await settleNext();
  }

  function drawn() {
    return [...document.querySelectorAll('.design-canvas img')].flatMap(
      (img) => /assets\/([^/]+)\/content/.exec(img.getAttribute('src') ?? '')?.[1] ?? [],
    );
  }
  async function settleNext(answer?: Settled) {
    await waitFor(() => expect(saves.length).toBeGreaterThan(0));
    await saves.shift()?.settle(answer);
  }
  async function upload(name: string) {
    const next = uploads[0] ?? '';
    const input = document.querySelector<HTMLInputElement>('.flow-upload-button input[type=file]');
    if (!input) throw new Error('이미지 올리기 단추가 없습니다.');
    fireEvent.change(input, { target: { files: [new File(['image'], name, { type: 'image/png' })] } });
    await waitFor(() => expect(JSON.stringify(session?.currentBlocks())).toContain(next));
  }
  const pictures = () =>
    [...document.querySelectorAll('.design-canvas img')].map((img) => img.getAttribute('src'));
  return { settleNext, upload, pictures, refused, saves };
}

const waiting = () => screen.queryByText('저장이 끝나면 이미지가 보입니다.');

it('편집 중에 올린 이미지는 저장이 끝난 뒤에 요청해 저절로 보여 준다', async () => {
  const page = await open();
  await page.upload('첫 그림.png');
  await waitFor(() => expect(waiting()).toBeTruthy());
  expect(page.pictures()).toEqual([]);

  await page.settleNext();
  expect(page.pictures()).toEqual([src(FIRST)]);
  expect(waiting()).toBeNull();
  expect(page.refused).toEqual([]);
});

it('저장하지 못한 이미지는 안내로 남고 다시 저장하면 보인다', async () => {
  const page = await open();
  await page.upload('첫 그림.png');
  await page.settleNext(new ApiError('network', 0, 'offline'));
  expect(waiting()).toBeTruthy();
  expect(page.pictures()).toEqual([]);

  fireEvent.click(screen.getByRole('button', { name: '다시 저장' }));
  await page.settleNext();
  expect(page.pictures()).toEqual([src(FIRST)]);
  expect(page.refused).toEqual([]);
});

it('저장하는 동안 이미지를 바꾸고 실행 취소와 다시 실행을 해도 저장된 그림만 요청한다', async () => {
  const page = await open();
  await page.upload('첫 그림.png');
  await waitFor(() => expect(page.saves).toHaveLength(1));
  // 짧은 사이에 이어진 같은 항목의 변경은 실행 취소 한 번으로 묶인다.
  vi.useFakeTimers({ now: Date.now() + 5_000, toFake: ['Date'] });
  await page.upload('둘째 그림.png');
  await page.settleNext();
  expect(page.pictures()).toEqual([]);
  await page.settleNext();
  expect(page.pictures()).toEqual([src(SECOND)]);

  fireEvent.click(screen.getByRole('button', { name: /^실행 취소/ }));
  expect(waiting()).toBeTruthy();
  await page.settleNext();
  expect(page.pictures()).toEqual([src(FIRST)]);

  fireEvent.click(screen.getByRole('button', { name: /^다시 실행/ }));
  expect(waiting()).toBeTruthy();
  await page.settleNext();
  expect(page.pictures()).toEqual([src(SECOND)]);
  expect(page.refused).toEqual([]);
});

it('문서를 열 때 있던 그림을 바꿨다가 되살리면 저장을 기다리지 않고, 저장이 실패해도 보여 준다', async () => {
  const page = await open(FIRST);
  expect(page.pictures()).toEqual([src(FIRST)]);
  await page.upload('둘째 그림.png');
  expect(waiting()).toBeTruthy();
  await page.settleNext();
  expect(page.pictures()).toEqual([src(SECOND)]);

  fireEvent.click(screen.getByRole('button', { name: /^실행 취소/ }));
  expect(page.pictures()).toEqual([src(FIRST)]);
  await page.settleNext(new ApiError('network', 0, 'offline'));
  expect(screen.getByRole('status', { name: '저장 상태' }).textContent).toBe('저장 실패');
  expect(page.pictures()).toEqual([src(FIRST)]);
  expect(page.refused).toEqual([]);
});

it('충돌에서 내 버전을 고르면 상대가 뺀 그림을 저장이 끝나기 전에도 보여 준다', async () => {
  const page = await open(FIRST);
  fireEvent.click(screen.getByRole('button', { name: /화면 속성으로$/ }));
  fireEvent.change(screen.getByLabelText(/^화면 설명/), { target: { value: '내 설명' } });
  await waitFor(() => expect(page.saves).toHaveLength(1));
  const theirs = withPicture(page.saves[0]?.blocks ?? [], SECOND);
  await page.settleNext({ theirs });
  const panel = within(await screen.findByRole('alert', { name: '저장 충돌' }));
  fireEvent.click(panel.getByRole('radio', { name: /^내 버전/ }));
  fireEvent.click(panel.getByRole('button', { name: '선택대로 저장' }));
  await waitFor(() => expect(page.saves).toHaveLength(1));
  expect(page.pictures()).toEqual([src(FIRST)]);
  await page.settleNext();
  expect(page.pictures()).toEqual([src(FIRST)]);
  expect(page.refused).toEqual([]);
});
