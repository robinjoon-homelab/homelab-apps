// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Asset } from '../../../../domain/asset/asset';
import type { StoredBlock } from '../../../../domain/document/block';
import { fakeServicesOf } from '../../../../config/fakeServices';
import { ServicesProvider } from '../../../../config/ServicesContext';
import { document as docFixture, paragraph, stored } from '../../../../test-support/fixtures';
import { MemoryStore } from '../../../outbound/memory/shared/store';
import type { DocumentEditorHandle } from './DocumentEditor';
import { AUTOSAVE_DELAY_MS, DocumentEditor } from './DocumentEditor';

afterEach(cleanup);

function setupEditor(initialBlocks: readonly StoredBlock[] = [stored(paragraph('para000001', ''))]) {
  const store = new MemoryStore({ userId: 'u1', login: 'owner', name: 'Owner', avatarUrl: '', owner: true });
  store.spaces = [
    {
      id: 'space-1',
      slug: 'agent-docs',
      name: 'Agent Docs',
      description: '',
      links: [],
      createdAt: '2026-01-01T00:00:00Z',
      archivedAt: null,
      lastActivityAt: null,
      documentCount: 1,
      permission: 'owner',
    },
  ];
  const baseServices = fakeServicesOf(store, 'UTC');
  const editorRef: { current: DocumentEditorHandle | null } = { current: null };
  const doc = docFixture({
    space: { id: 'space-1', slug: 'agent-docs', name: 'Agent Docs' },
    permission: 'edit',
    blocks: initialBlocks,
  });
  store.documents.set(doc.id, doc);
  const session = baseServices.openEditor(doc);
  session.setWritable(true);

  const services = {
    ...baseServices,
    assets: {
      ...baseServices.assets,
      // The preview gateway has no image decoder and returns image/* for every URL.
      importUrl: async (space: string, url: string) => ({
        ...(await baseServices.assets.importUrl(space, url)),
        mediaType: 'image/png',
      }),
      upload: (_space: string, file: Parameters<typeof baseServices.assets.upload>[1]) => {
        const asset: Asset = {
          id: store.nextId('asset'),
          mediaType: file.type,
          size: file.size,
          fileName: file.name,
          contentUrl: '/api/assets/mockup/content',
        };
        store.assets.set(asset.id, { asset, url: asset.contentUrl });
        return Promise.resolve({ ok: true as const, value: asset });
      },
    },
  };

  render(
    <MemoryRouter>
      <ServicesProvider services={services}>
        <DocumentEditor
          ref={editorRef}
          document={doc}
          session={session}
          editable
          threads={[]}
          activeThreadId={null}
          reanchoring={false}
          mentionLogins={[]}
          onActivateThread={() => undefined}
          onRequestComment={() => undefined}
          onReanchor={() => undefined}
          onContentChange={() => undefined}
          onMessage={() => undefined}
        />
      </ServicesProvider>
    </MemoryRouter>,
  );

  const saved = () => store.document(doc.id).blocks;
  const flush = () =>
    act(async () => {
      await editorRef.current?.flushSave();
    });
  return { assets: store.assets, session, saved, flush };
}

function dispatchPaste(target: Element, options: { text?: string; html?: string; files?: File[] }) {
  const event = new Event('paste', { bubbles: true, cancelable: true });
  const data = {
    files: options.files ?? [],
    types: [
      ...(options.files && options.files.length > 0 ? ['Files'] : []),
      ...(options.html !== undefined ? ['text/html'] : []),
      ...(options.text !== undefined ? ['text/plain'] : []),
    ],
    getData: (type: string) => {
      if (type === 'text/plain') return options.text ?? '';
      if (type === 'text/html') return options.html ?? '';
      return '';
    },
  };
  Object.defineProperty(event, 'clipboardData', { value: data });
  act(() => {
    target.dispatchEvent(event);
  });
}

describe('DocumentEditor paste workflow', () => {
  it('imports the pasted public URL only after the user chooses to replace it', async () => {
    const { assets, saved, flush } = setupEditor();
    const textbox = await screen.findByRole('textbox', { name: '문서 본문' });
    const url = 'https://images.example.com/photo/123?auto=format';

    dispatchPaste(textbox, { text: url });
    const importButton = await screen.findByRole('button', { name: '이미지로 가져오기' });
    await flush();
    expect(saved()).toMatchObject([{ type: 'paragraph', text: `[${url}](${url})` }]);
    expect(assets.size).toBe(0);

    fireEvent.click(importButton);
    await waitFor(() => expect(screen.queryByRole('button', { name: '가져오는 중…' })).toBeNull());
    await flush();
    const [image] = saved();
    if (image?.type !== 'image') throw new Error('Missing imported image');
    expect(saved()).toHaveLength(1);
    expect(assets.get(image.assetId)?.url).toBe(url);
  });

  it('keeps an earlier paragraph containing the same URL', async () => {
    const url = 'https://images.example.com/photo/123?auto=format';
    const { saved, flush } = setupEditor([
      stored(paragraph('para000001', '')),
      stored(paragraph('para000000', url)),
    ]);
    const textbox = await screen.findByRole('textbox', { name: '문서 본문' });

    dispatchPaste(textbox, { text: url });
    fireEvent.click(await screen.findByRole('button', { name: '이미지로 가져오기' }));
    await waitFor(() => expect(screen.queryByRole('button', { name: '가져오는 중…' })).toBeNull());
    await flush();
    expect(saved().some((block) => block.type === 'image')).toBe(true);
    expect(saved().find((block) => block.id === 'para000000')).toMatchObject({
      id: 'para000000',
      type: 'paragraph',
      text: url,
    });
  });

  it.each(['before', 'during'])('keeps the URL draft when write access closes %s import', async (when) => {
    const { assets, session, saved, flush } = setupEditor();
    const textbox = await screen.findByRole('textbox', { name: '문서 본문' });
    const url = 'https://images.example.com/photo/456';
    const before = saved();
    if (when === 'before') session.setWritable(false);
    dispatchPaste(textbox, { text: url });
    const draft = session.currentBlocks();
    fireEvent.click(await screen.findByRole('button', { name: '이미지로 가져오기' }));
    if (when === 'during') {
      expect(screen.getByRole('button', { name: '가져오는 중…' })).toBeDefined();
      session.setWritable(false);
    }
    await waitFor(() => expect(screen.queryByRole('button', { name: '가져오는 중…' })).toBeNull());
    await flush();
    expect(saved()).toEqual(before);
    expect(session.currentBlocks()).toEqual(draft);
    expect(textbox.textContent).toContain(url);
    if (when === 'before') expect(assets.size).toBe(0);
  });

  it('stores a pasted HTML file as a mockup but keeps arbitrary clipboard HTML as plain text', async () => {
    const { assets, saved, flush } = setupEditor();
    const textbox = await screen.findByRole('textbox', { name: '문서 본문' });

    dispatchPaste(textbox, { html: '<div onclick="alert(1)">hello</div>', text: 'hello' });
    expect(assets.size).toBe(0);
    const htmlFile = new File(['<h1>Mockup</h1>'], 'login.html', { type: 'text/html' });
    dispatchPaste(textbox, { files: [htmlFile] });
    await waitFor(async () => {
      await flush();
      expect(saved()).toMatchObject([
        { id: 'para000001', type: 'paragraph', text: 'hello' },
        { type: 'image', alt: 'login.html', caption: 'mockup' },
      ]);
    });
    const image = saved()[1];
    if (image?.type !== 'image') throw new Error('Missing HTML mockup');
    expect(assets.get(image.assetId)?.asset).toMatchObject({
      fileName: 'login.html',
      mediaType: 'text/html',
      size: htmlFile.size,
    });
  });
});

it('waits until composition ends to autosave an input with the existing block ID', async () => {
  const { saved } = setupEditor([stored(paragraph('para000001', '원문'))]);
  const editor = await screen.findByRole('textbox', { name: '문서 본문' });
  vi.useFakeTimers();
  try {
    dispatchPaste(editor, { text: '한글' });
    fireEvent.compositionStart(editor);
    await act(() => vi.advanceTimersByTimeAsync(AUTOSAVE_DELAY_MS + 50));
    expect(saved()).toMatchObject([paragraph('para000001', '원문')]);
    fireEvent.compositionEnd(editor, { data: '한글' });
    await act(() => vi.advanceTimersByTimeAsync(AUTOSAVE_DELAY_MS + 50));
    expect(saved()).toMatchObject([paragraph('para000001', '한글원문')]);
  } finally {
    vi.useRealTimers();
  }
});

it.each(['file', 'url'] as const)(
  'ignores a delayed %s after edit permission is withdrawn and restored',
  async (kind) => {
    const { session, saved, flush } = setupEditor([stored(paragraph('para000001', '원문'))]);
    const editor = await screen.findByRole('textbox', { name: '문서 본문' });
    dispatchPaste(
      editor,
      kind === 'file'
        ? { files: [new File(['image'], 'file.png', { type: 'image/png' })] }
        : { text: 'https://images.example.com/file.png' },
    );
    session.setWritable(false);
    session.setWritable(true);
    await act(async () => {
      await Promise.resolve();
    });
    await flush();
    expect(saved()).toMatchObject([paragraph('para000001', '원문')]);
    expect(session.currentBlocks()).toEqual([paragraph('para000001', '원문')]);
  },
);
