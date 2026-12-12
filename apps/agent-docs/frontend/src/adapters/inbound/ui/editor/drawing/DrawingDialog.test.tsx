// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { useEffect, useState, type ReactNode } from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { DrawingSaveResult } from './drawingTypes';

type Scene = { elements: { id: string; version: number }[] };

vi.mock('@excalidraw/excalidraw', () => {
  const Excalidraw = ({
    excalidrawAPI,
    initialData,
    viewModeEnabled,
    onChange,
    children,
  }: {
    initialData: Scene;
    excalidrawAPI?: (api: unknown) => void;
    viewModeEnabled?: boolean;
    onChange?: (elements: readonly unknown[], appState: { viewBackgroundColor: string }) => void;
    children?: ReactNode;
  }) => {
    const [elements, setElements] = useState(
      initialData.elements.length ? initialData.elements : [{ id: 'e1', version: 1 }],
    );
    useEffect(() => {
      onChange?.(elements, { viewBackgroundColor: '#ffffff' });
    }, [elements, onChange]);

    useEffect(() => {
      excalidrawAPI?.({
        getSceneElements: () => elements,
        getSceneElementsIncludingDeleted: () => elements,
        getAppState: () => ({ viewBackgroundColor: '#ffffff' }),
        getFiles: () => ({}),
      });
    }, [elements, excalidrawAPI]);

    return (
      <div data-testid="excalidraw-canvas" data-view-mode={String(Boolean(viewModeEnabled))}>
        {elements.map((element) => (
          <span key={element.id}>
            도형 {element.id} 버전 {element.version}
          </span>
        ))}
        <button
          type="button"
          disabled={viewModeEnabled}
          onClick={() => setElements([{ id: 'e1', version: 2 }])}
        >
          모의 그리기
        </button>
        {children}
      </div>
    );
  };
  const MainMenu = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
  MainMenu.DefaultItems = {
    Export: () => null,
    SearchMenu: () => null,
    ClearCanvas: () => null,
    ChangeCanvasBackground: () => null,
  };
  return {
    Excalidraw,
    MainMenu,
    MIME_TYPES: { excalidraw: 'application/vnd.excalidraw+json' },
    hashElementsVersion: (elements: readonly { version?: number }[]) =>
      elements.map((item) => String(item.version ?? 0)).join(','),
    loadFromBlob: async (blob: Blob) => ({
      ...(JSON.parse(await blob.text()) as Scene),
      appState: {},
      files: {},
    }),
    serializeAsJSON: (elements: readonly unknown[]) => JSON.stringify({ type: 'excalidraw', elements }),
    exportToSvg: () => {
      const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
      return Promise.resolve(svg);
    },
  };
});

import DrawingDialog from './DrawingDialog';

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

function installMediaQuery(initialNarrow: boolean) {
  let matches = initialNarrow;
  const listeners = new Set<() => void>();
  vi.stubGlobal('matchMedia', () => ({
    get matches() {
      return matches;
    },
    addEventListener: (_type: string, listener: () => void) => {
      listeners.add(listener);
    },
    removeEventListener: (_type: string, listener: () => void) => {
      listeners.delete(listener);
    },
  }));
  return (nextNarrow: boolean) => {
    matches = nextNarrow;
    for (const listener of listeners) listener();
  };
}

function DrawingEditor({ editable = true, failSave = false }: { editable?: boolean; failSave?: boolean }) {
  const [open, setOpen] = useState(true);
  const [dirty, setDirty] = useState(false);
  const [scene, setScene] = useState<string | null>(null);
  const pair = { svgAssetId: 'svg-2', sceneAssetId: 'scene-2' };
  const blockId = 'draw000001';
  if (!open) return <button onClick={() => setOpen(true)}>저장한 그림 열기</button>;
  return (
    <>
      {dirty && <p>저장하지 않은 그림</p>}
      <DrawingDialog
        target={
          scene === null
            ? { kind: 'new', key: 'k1', anchorBlockId: null }
            : { kind: 'edit', key: 'k1', blockId, pair }
        }
        editable={editable}
        theme="light"
        loadScene={() => Promise.resolve(scene)}
        onMeaningfulInput={() => undefined}
        reserveInput={() => null}
        onSave={({ snapshot }): Promise<DrawingSaveResult> => {
          if (failSave) return Promise.resolve({ kind: 'kept', message: '권한이 없어 저장하지 못했습니다.' });
          setScene(snapshot.sceneJson);
          return Promise.resolve({ kind: 'saved', blockId, pair });
        }}
        onClose={() => setOpen(false)}
        onDraftChange={setDirty}
      />
    </>
  );
}

function expectReadOnly() {
  expect(screen.getByTestId('excalidraw-canvas').getAttribute('data-view-mode')).toBe('true');
  expect(screen.getByRole<HTMLButtonElement>('button', { name: '저장' }).disabled).toBe(true);
  expect(screen.getByRole<HTMLButtonElement>('button', { name: '장면 파일로 내려받기' }).disabled).toBe(
    false,
  );
  expect(screen.getByText('저장하지 않은 그림')).toBeDefined();
  expect(screen.getByText('도형 e1 버전 2')).toBeDefined();
}

async function saveAndReopen() {
  const save = screen.getByRole<HTMLButtonElement>('button', { name: '저장' });
  expect(save.disabled).toBe(false);
  fireEvent.click(save);
  fireEvent.click(await screen.findByRole('button', { name: '저장한 그림 열기' }));
  expect(await screen.findByText('도형 e1 버전 2')).toBeDefined();
  expect(screen.queryByText('저장하지 않은 그림')).toBeNull();
}

describe('DrawingDialog viewport and permission draft retention', () => {
  it('switches to read-only below 1024px and saves the retained drawing once wide again', async () => {
    const setNarrow = installMediaQuery(false);
    render(<DrawingEditor />);
    const canvas = await screen.findByTestId('excalidraw-canvas');
    expect(screen.queryByText('저장하지 않은 그림')).toBeNull();

    fireEvent.click(screen.getByRole('button', { name: '모의 그리기' }));
    expect(screen.getByText('저장하지 않은 그림')).toBeDefined();
    expect(canvas.getAttribute('data-view-mode')).toBe('false');

    act(() => setNarrow(true));
    expectReadOnly();
    expect(screen.getByRole('alert').textContent).toContain('1023px');

    act(() => setNarrow(false));
    expect(canvas.getAttribute('data-view-mode')).toBe('false');
    await saveAndReopen();
  });

  it('keeps the drawing across a refused save and a permission loss until editing returns', async () => {
    installMediaQuery(false);
    const view = render(<DrawingEditor failSave />);
    fireEvent.click(await screen.findByRole('button', { name: '모의 그리기' }));
    fireEvent.click(screen.getByRole('button', { name: '저장' }));
    expect((await screen.findByRole('status')).textContent).toContain('권한이 없어');
    expect(screen.getByText('저장하지 않은 그림')).toBeDefined();

    view.rerender(<DrawingEditor editable={false} />);
    expectReadOnly();
    expect(screen.getByRole('alert').textContent).toContain('장면 파일로 내려받아 보관하세요');

    view.rerender(<DrawingEditor />);
    expect(screen.queryByRole('alert')).toBeNull();
    await saveAndReopen();
  });
});
