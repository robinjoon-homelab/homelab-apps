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

type Held = { blocks: readonly Block[]; settle: (error?: Error) => Promise<void> };

/** 저장을 하나씩 붙잡아 두는 서버다. 지금 저장된 본문이 참조하지 않는 첨부는 진짜 서버처럼 주지 않는다. */
async function open() {
  const store = seededStore();
  const services = fakeServicesOf(store);
  const saves: Held[] = [];
  const refused: string[] = [];
  let body = JSON.stringify(store.document('doc-sign-in').blocks);
  let version = store.document('doc-sign-in').version;
  const gateway: Partial<DocumentGateway> = {
    get: () => Promise.resolve(store.document('doc-sign-in')),
    saveContent: (_id, _version, blocks) =>
      new Promise((resolve, reject) => {
        saves.push({
          blocks,
          settle: (error) =>
            act(async () => {
              if (error) reject(error);
              else {
                body = JSON.stringify(blocks);
                version += 1;
                resolve({
                  kind: 'saved',
                  version,
                  revision: 1,
                  blocks: blocks.map((block) => stored(withoutHash(block))),
                });
              }
              await new Promise((done) => setTimeout(done));
            }),
        });
      }),
  };
  const uploads = [FIRST, SECOND];
  let session: DocumentEditorSession | undefined;
  observer = new MutationObserver(() => {
    for (const id of drawn()) if (!body.includes(id)) refused.push(id);
  });
  observer.observe(document.body, { subtree: true, childList: true, attributes: true });
  render(
    <MemoryRouter initialEntries={['/s/agent-docs/d/doc-sign-in']}>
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
  const palette = within(screen.getByRole('complementary', { name: '요소 추가' }));
  fireEvent.click(palette.getByRole('button', { name: '이미지 자리' }));
  await settleNext();

  function drawn() {
    return [...document.querySelectorAll('.design-canvas img')].flatMap(
      (img) => /assets\/([^/]+)\/content/.exec(img.getAttribute('src') ?? '')?.[1] ?? [],
    );
  }
  async function settleNext(error?: Error) {
    await waitFor(() => expect(saves.length).toBeGreaterThan(0));
    await saves.shift()?.settle(error);
  }
  async function upload(name: string) {
    const left = uploads.length;
    const input = document.querySelector<HTMLInputElement>('.flow-image-upload input[type=file]');
    if (!input) throw new Error('이미지 올리기 단추가 없습니다.');
    fireEvent.change(input, { target: { files: [new File(['image'], name, { type: 'image/png' })] } });
    await waitFor(() => expect(uploads).toHaveLength(left - 1));
    await waitFor(() =>
      expect(JSON.stringify(session?.currentBlocks())).toContain(left === 2 ? FIRST : SECOND),
    );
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
