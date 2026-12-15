// @vitest-environment jsdom
import { render, fireEvent, cleanup, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import type { Services } from '../../../../../../config/ServicesContext';
import { ServicesProvider } from '../../../../../../config/ServicesContext';
import type { DesignObject, FlowDesignBlock } from '../../../../../../domain/document/designBlock';
import { useState } from 'react';
import type { DesignAddress } from '../../../../../../domain/flow/designScene';
import { asText } from '../../../../../../domain/flow/designValue';
import { DocumentAssetScope } from '../DocumentAssetScope';
import { MemoryRouter } from 'react-router';
import { inspectDesignCanvas } from './DesignCanvasDiagnostics';
import { DesignCanvas, DesignCanvasView } from './DesignCanvas';
import { DesignHistoricalSnapshot } from './DesignHistoricalSnapshot';

afterEach(cleanup);
const block = (design: DesignObject): FlowDesignBlock => ({
  id: asText(design.id) ?? '',
  type: 'flowDesign',
  design,
});
const root = (children: readonly DesignObject[]) => ({
  kind: 'box',
  id: 'root',
  layout: { mode: 'column' },
  children,
});
const blocks = [
  block({ kind: 'settings', id: 'config', frame: 'phone' }),
  block({
    kind: 'screen',
    id: 'screen',
    root: root([
      {
        kind: 'box',
        id: 'button',
        role: 'button',
        accessibleName: '저장',
        layout: { mode: 'row' },
        children: [{ kind: 'text', id: 'caption', text: '기본 문구' }],
      },
      { kind: 'image', id: 'photo', asset: 'photo-file', alt: '첨부 사진' },
      { kind: 'icon', id: 'caret', icon: { builtin: 'chevron-down' }, ink: '#334455' },
      { kind: 'text', id: 'malicious', text: '<script>unused</script>' },
    ]),
  }),
  block({
    kind: 'state',
    id: 'changed',
    screen: 'screen',
    frame: { width: 400 },
    changes: [{ op: 'set', target: { owner: 'screen', node: 'caption' }, fields: { text: '바뀐 문구' } }],
  }),
  block({
    kind: 'annotation',
    id: 'note',
    screen: 'screen',
    target: { owner: 'screen', node: 'button' },
    name: '버튼',
  }),
];
const services: Partial<Services> = {
  assets: {
    contentUrl: (id, doc) => '/authorized/' + (doc ?? 'global') + '/' + id,
    upload: () => Promise.reject(new Error('read only')),
    importUrl: () => Promise.reject(new Error('read only')),
    htmlSource: () => Promise.reject(new Error('read only')),
    sceneSource: () => Promise.reject(new Error('read only')),
  },
};
it('shows the comment revision with its own theme, mode, authored colors and selected layer', async () => {
  const snapshot = (theme: DesignObject) => [
    block({ kind: 'settings', id: 'config', frame: 'phone', theme }),
    block({
      kind: 'screen',
      id: 'screen',
      themeMode: 'hl-dark',
      root: root([
        { ...root([]), id: 'button', library: { component: 'wa-button', text: '확인' } },
        { kind: 'text', id: 'label', text: '설명 문구', style: { text: { color: '#ee7722' } } },
      ]),
    }),
    block({
      kind: 'annotation',
      id: 'note',
      screen: 'screen',
      target: { owner: 'screen', node: 'button' },
      name: '버튼',
    }),
  ];
  const history = (current: FlowDesignBlock[]) => (
    <ServicesProvider services={services as Services}>
      <DesignHistoricalSnapshot
        blocks={snapshot({ systemId: 'minimal', version: '0.2.0' })}
        current={current}
        blockId="note"
        revision={4}
        onClose={() => undefined}
        onSelectScreen={() => undefined}
        onComments={() => undefined}
        onInfo={() => undefined}
        onPanelCollapse={() => undefined}
        threadCard={null}
        threads={[]}
      />
    </ServicesProvider>
  );
  const { container, rerender } = render(history(snapshot({ systemId: 'homelab', version: '0.3.0' })));
  const frame = await screen.findByTitle<HTMLIFrameElement>('Minimal 0.2.0 · 확인');
  expect(frame.parentElement?.classList.contains('is-selected')).toBe(true);
  const canvas = container.querySelector<HTMLElement>('.design-canvas');
  expect(canvas?.style.backgroundColor).toBe('rgb(13, 18, 32)');
  expect(canvas?.style.color).toBe('rgb(241, 245, 255)');
  expect(screen.getByText('설명 문구').style.color).toBe('rgb(238, 119, 34)');
  expect(screen.getByText('댓글을 단 뒤 문서 전체 테마가 바뀌었습니다.')).toBeTruthy();
  expect(screen.getByText('문서 전체 테마')).toBeTruthy();
  expect(screen.getByText('그때').nextElementSibling?.textContent).toBe('Minimal 0.2.0');
  expect(screen.getByText('지금').nextElementSibling?.textContent).toBe('Homelab 0.3.0');
  expect(screen.queryByText('차이가 없습니다.')).toBeNull();
  expect(screen.queryByText('댓글을 단 뒤 바뀐 것이 없습니다.')).toBeNull();
  rerender(history(snapshot({ version: '0.2.0', systemId: 'minimal' })));
  expect(screen.queryByText('문서 전체 테마')).toBeNull();
  expect(screen.getByText('댓글을 단 뒤 바뀐 것이 없습니다.')).toBeTruthy();
  expect(screen.getByText('차이가 없습니다.')).toBeTruthy();
  rerender(history(blocks));
  expect(screen.getByText('디자인이 바뀌었습니다.')).toBeTruthy();
  expect(
    screen.getByText('문서 전체 테마').parentElement?.querySelector(':scope > div:last-child p')?.textContent,
  ).toBe('원본 스타일');
});

it('renders the current state, resolves document-owned assets, and activates the closest annotated frame', () => {
  function InteractiveCanvas() {
    const [selection, select] = useState<DesignAddress | null>(null),
      [annotation, activate] = useState<DesignAddress | null>(null);
    return (
      <>
        <DesignCanvas
          blocks={blocks}
          screen="screen"
          state="changed"
          selection={selection}
          onSelect={select}
          onActivate={activate}
        />
        <output>{annotation?.node}</output>
      </>
    );
  }
  const mounted = render(
    <ServicesProvider services={services as Services}>
      <DocumentAssetScope documentId="doc-id">
        <InteractiveCanvas />
      </DocumentAssetScope>
    </ServicesProvider>,
  );
  expect(mounted.container.querySelector('.design-canvas')?.getAttribute('style')).toContain('400px');
  expect(mounted.container.querySelector('[data-design-node="caret"] path')?.getAttribute('d')).toBe(
    'M4 6l4 4 4-4',
  );
  expect(screen.getByAltText('첨부 사진').getAttribute('src')).toBe('/authorized/doc-id/photo-file');
  expect(screen.getByText('<script>unused</script>')).toBeTruthy();
  expect(mounted.container.querySelector('script')).toBeNull();
  fireEvent.click(screen.getByText('바뀐 문구'));
  expect(
    mounted.container.querySelector('.design-canvas-layer.is-selected')?.getAttribute('data-design-node'),
  ).toBe('caption');
  expect(mounted.container.querySelector('output')?.textContent).toBe('button');
});
it('renders vector paths as SVG drawing elements', () => {
  const drawing = [
    block({
      kind: 'screen',
      id: 's',
      root: root([
        {
          id: 'v',
          kind: 'vector',
          fillRule: 'nonzero',
          contours: [
            {
              id: 'c',
              closed: false,
              vertices: [
                { id: 'a', x: 0, y: 0, out: { x: 5, y: 10 } },
                { id: 'b', x: 30, y: 20, in: { x: -3, y: 2 } },
              ],
            },
          ],
          style: { strokes: [{ id: 's', width: 2, paint: { id: 'f', kind: 'solid', color: '#335577' } }] },
        },
      ]),
    }),
  ];
  const { container } = render(
    <ServicesProvider services={services as Services}>
      <DesignCanvas blocks={drawing} screen="s" />
    </ServicesProvider>,
  );
  expect(container.querySelector('svg path')?.getAttribute('d')).toContain('C');
});

it('renders document-scoped attachments and internal links on a note without application services', () => {
  const note = block({
    kind: 'screen',
    id: 'n',
    frame: 'note',
    description: '[파일](asset:picture) [문서](doc:other)',
  });
  render(
    <MemoryRouter>
      <DesignCanvasView blocks={[note]} screen="n" assetUrl={(id) => '/document-assets/' + id} />
    </MemoryRouter>,
  );
  expect(screen.getByRole('link', { name: '파일' }).getAttribute('href')).toBe('/document-assets/picture');
  expect(screen.getByRole('link', { name: '문서' }).getAttribute('href')).toBe('/d/other');
});

it('registers attachment faces before measuring, records a failed font and detaches it on unmount', async () => {
  let finish: () => void = () => undefined;
  const pending = new Promise<void>((resolve) => {
    finish = resolve;
  });
  class TestFont {
    constructor(
      readonly family: string,
      readonly source: string,
    ) {}
    async load() {
      await pending;
      throw Error('invalid font');
    }
  }
  const fontSet = Object.assign(new Set<TestFont>(), { ready: Promise.resolve() });
  const old = Object.getOwnPropertyDescriptor(document, 'fonts');
  vi.stubGlobal('FontFace', TestFont);
  Object.defineProperty(document, 'fonts', { configurable: true, value: fontSet });
  try {
    const custom = block({
      kind: 'screen',
      id: 's',
      root: root([
        { id: 'text', kind: 'text', text: '첨부', style: { text: { font: { asset: 'asset-font' } } } },
      ]),
    });
    const rendered = render(
      <DesignCanvasView blocks={[custom]} screen="s" assetUrl={(id) => '/authorized/' + id} />,
    );
    expect(fontSet.size).toBe(1);
    const el = rendered.container.querySelector<HTMLElement>('.design-canvas');
    if (!el) throw Error('missing canvas');
    const measured = inspectDesignCanvas(el);
    finish();
    expect((await measured).warnings).toContain('첨부 글꼴을 불러오지 못했습니다: asset-font');
    rendered.unmount();
    expect(fontSet.size).toBe(0);
  } finally {
    if (old) Object.defineProperty(document, 'fonts', old);
    else Reflect.deleteProperty(document, 'fonts');
    vi.unstubAllGlobals();
  }
});

it('lets an enclosing hotspot receive clicks when a state disables its annotated child', () => {
  const nested = [
    ...blocks,
    block({
      id: 'inner',
      kind: 'annotation',
      screen: 'screen',
      name: '버튼 문구',
      target: { owner: 'screen', node: 'caption' },
    }),
    block({
      id: 'hidden',
      kind: 'annotation',
      screen: 'screen',
      state: 'changed',
      enabled: false,
      name: '버튼 문구',
      target: { owner: 'screen', node: 'caption' },
    }),
  ];
  function Interactive({ state }: { state?: string }) {
    const [activated, activate] = useState('');
    return (
      <>
        <DesignCanvasView
          blocks={nested}
          screen="screen"
          state={state}
          assetUrl={() => ''}
          onActivate={(address) => activate(address.node)}
        />
        <output>{activated}</output>
      </>
    );
  }
  const result = render(<Interactive />);
  fireEvent.click(screen.getByText('기본 문구'));
  expect(result.container.querySelector('output')?.textContent).toBe('caption');
  result.rerender(<Interactive state="changed" />);
  fireEvent.click(screen.getByText('바뀐 문구'));
  expect(result.container.querySelector('output')?.textContent).toBe('button');
});

it('retains reading position for selection links but starts a different state at the top', () => {
  const show = (state?: string, selection?: DesignAddress) => (
    <DesignCanvasView
      blocks={blocks}
      screen="screen"
      state={state}
      selection={selection}
      assetUrl={() => ''}
    />
  );
  const ui = render(show());
  const viewer = () => ui.container.querySelector<HTMLElement>('.design-canvas');
  const initial = viewer();
  if (!initial) throw Error('Missing canvas');
  initial.scrollTop = 140;
  ui.rerender(show(undefined, { owner: 'screen', node: 'button' }));
  expect(viewer()?.scrollTop).toBe(140);
  ui.rerender(show('changed'));
  expect(viewer()?.scrollTop).toBe(0);
});

it('projects supplier sizing and paint only on catalog themes while preserving explicit styles', () => {
  const shape = {
    kind: 'shape',
    geometry: { kind: 'ellipse', center: { x: 50, y: 50 }, radii: { x: 50, y: 50 } },
    size: { x: { mode: 'percent', percent: 55.5 }, y: { mode: 'fixed', px: 42 } },
  };
  const renderTheme = (systemId: string, version: string) => (
    <DesignCanvasView
      screen="s"
      assetUrl={() => ''}
      blocks={[
        block({ id: 'cfg', kind: 'settings', theme: { systemId, version } }),
        block({
          kind: 'screen',
          id: 's',
          root: root([
            { id: 'shape', ...shape },
            {
              id: 'line',
              kind: 'shape',
              geometry: { kind: 'line', from: { x: 0, y: 1 }, to: { x: 50, y: 1 } },
              style: { fill: '#123456' },
            },
            { id: 'authored', ...shape, style: { fill: '#123456' } },
            { id: 'box', kind: 'box', layout: { mode: 'column' }, children: [] },
          ]),
        }),
      ]}
    />
  );
  const { container, rerender } = render(renderTheme('homelab', '0.3.0'));
  const node = (id: string) => container.querySelector<HTMLElement>('[data-design-node="' + id + '"]');
  const fill = (id: string) => node(id)?.querySelector('path')?.getAttribute('fill');
  expect(node('shape')?.dataset.shape).toBeUndefined();
  expect(node('box')?.style.backgroundColor).toBe('');
  rerender(renderTheme('homelab', '0.4.0'));
  expect(node('shape')?.dataset).toMatchObject({
    kind: 'shape',
    shape: 'ellipse',
    width: 'percent',
    height: 'fixed',
  });
  expect(node('shape')?.style.getPropertyValue('--hl-primitive-width')).toBe('55.5%');
  expect(node('shape')?.style.getPropertyValue('--hl-primitive-height')).toBe('42px');
  expect(fill('shape')).toBe('#006358');
  expect(node('shape')?.querySelector('svg')?.getAttribute('viewBox')).toBe('0 0 100 100');
  expect(node('shape')?.querySelector('svg')?.getAttribute('preserveAspectRatio')).toBe('none');
  expect(node('line')?.querySelector('path[stroke="#123456"]')).toBeTruthy();
  expect(fill('authored')).toBe('#123456');
  expect(node('box')?.style.borderRadius).toBe('10px');
  rerender(renderTheme('minimal', '0.3.0'));
  expect(fill('shape')).toBe('#2445df');
  expect(fill('authored')).toBe('#123456');
  expect(node('box')?.style.borderRadius).toBe('4px');
});
