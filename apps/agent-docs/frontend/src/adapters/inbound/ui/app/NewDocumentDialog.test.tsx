// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { ServicesProvider } from '../../../../config/ServicesContext';
import { fakeServicesOf } from '../../../../config/fakeServices';
import { seededStore } from '../../../outbound/memory/shared/seed';
import { defaultDesignTheme, findDesignTheme } from '../pages/document/design/designSystemCatalog';
import { NewDocumentDialog } from './NewDocumentDialog';
import { ShellProvider } from './ShellContext';

const ignore = () => undefined;

if (typeof HTMLDialogElement.prototype.showModal !== 'function') {
  HTMLDialogElement.prototype.showModal = function showModal() {
    this.open = true;
  };
}

afterEach(cleanup);

function setup() {
  const store = seededStore();
  render(
    <ServicesProvider services={fakeServicesOf(store)}>
      <ShellProvider
        shell={{
          spaces: [],
          currentSpaceSlug: 'agent-docs',
          refreshSpaces: ignore,
          refreshTree: ignore,
          treeVersion: 0,
          openPalette: ignore,
          openNewDocument: ignore,
        }}
      >
        <MemoryRouter>
          <Routes>
            <Route
              path="/"
              element={
                <NewDocumentDialog
                  spaceSlug="agent-docs"
                  initialPath="notes/"
                  onClose={ignore}
                  onCreated={ignore}
                />
              }
            />
            <Route path="/s/:space/d/:id" element={<h1>만든 문서</h1>} />
          </Routes>
        </MemoryRouter>
      </ShellProvider>
    </ServicesProvider>,
  );
  return store;
}

describe('NewDocumentDialog', () => {
  it('asks for no document type and saves the document theme once in a blank v4 flow', async () => {
    const store = setup();
    expect(screen.queryByLabelText('문서 유형')).toBeNull();
    expect(screen.getByLabelText<HTMLInputElement>('경로').value).toBe('notes/');
    expect(screen.getByText(/기본 테마/).textContent).toContain('M-01');
    fireEvent.change(screen.getByLabelText('화면 ID 접두어'), { target: { value: '' } });
    expect(screen.getByText(/기본 테마/).textContent).toContain('S-01');
    fireEvent.change(screen.getByLabelText('화면 ID 접두어'), { target: { value: 'ab' } });
    fireEvent.change(screen.getByLabelText('문서 기본 틀'), { target: { value: 'desktop' } });
    fireEvent.change(screen.getByLabelText('제목'), { target: { value: '모바일 화면' } });
    fireEvent.change(screen.getByLabelText('경로'), { target: { value: 'notes/mobile' } });
    const hint = screen.getByText(/기본 테마/).textContent;
    expect(hint).toContain('AB-01');
    fireEvent.click(screen.getByRole('button', { name: '문서 만들기' }));
    await screen.findByRole('heading', { name: '만든 문서' });

    const documents = [...store.documents.values()];
    const flow = documents.find((doc) => doc.path === 'notes/mobile');
    expect(flow?.title).toBe('모바일 화면');
    expect(documents.some((doc) => doc.path === 'notes')).toBe(false);
    expect(flow?.blocks).toMatchObject([
      {
        type: 'flowDesign',
        design: { kind: 'settings', modelVersion: 4, frame: 'desktop', theme: defaultDesignTheme },
      },
      { type: 'flowDesign', design: { kind: 'screen', code: 'AB-01', root: { children: [] } } },
    ]);
    const saved = flow?.blocks[0];
    if (saved?.type !== 'flowDesign') throw Error('Missing settings');
    const theme = findDesignTheme(saved.design.theme);
    if (!theme) throw Error('Missing default theme');
    expect(hint).toContain(`${theme.label} ${theme.version}`);
    expect(flow?.blocks[1]).not.toHaveProperty('design.theme');
  });

  it('keeps the input and creates nothing when the title is missing or the path is taken', async () => {
    const store = setup();
    const before = store.documents.size;
    fireEvent.change(screen.getByLabelText('경로'), { target: { value: 'notes/mobile' } });
    fireEvent.click(screen.getByRole('button', { name: '문서 만들기' }));
    expect((await screen.findByRole('alert')).textContent).toBe('제목을 입력하세요.');

    fireEvent.change(screen.getByLabelText('제목'), { target: { value: '다시 만든 로그인' } });
    fireEvent.change(screen.getByLabelText('경로'), { target: { value: 'design/sign-in' } });
    fireEvent.click(screen.getByRole('button', { name: '문서 만들기' }));
    expect(await screen.findByText('같은 경로의 문서가 이미 있습니다.')).toBeDefined();
    expect(screen.getByLabelText<HTMLInputElement>('제목').value).toBe('다시 만든 로그인');
    expect(store.documents.size).toBe(before);
  });

  it('asks for a name instead of taking the folder path when the prefilled path is submitted as is', async () => {
    const store = setup();
    const before = store.documents.size;
    fireEvent.change(screen.getByLabelText('제목'), { target: { value: '메모 화면' } });
    fireEvent.click(screen.getByRole('button', { name: '문서 만들기' }));

    expect((await screen.findByRole('alert')).textContent).toContain('경로 끝에 문서 이름을 넣으세요.');
    expect(screen.getByLabelText<HTMLInputElement>('경로').value).toBe('notes/');
    expect(store.documents.size).toBe(before);
  });
});
