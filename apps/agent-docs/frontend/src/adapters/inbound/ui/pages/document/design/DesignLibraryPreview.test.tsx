// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { afterEach, expect, it } from 'vitest';
import type { DesignObject, FlowDesignBlock } from '../../../../../../domain/document/designBlock';
import { DesignCanvasView } from './DesignCanvas';

afterEach(cleanup);

const homelab = { systemId: 'homelab', version: '0.2.0' };
const minimal = { systemId: 'minimal', version: '0.1.0' };
const homelabTheme = { systemId: 'homelab', version: '0.3.0' };
const minimalTheme = { systemId: 'minimal', version: '0.2.0' };
const button = { ...homelab, component: 'wa-button', text: '편집 마치기' };

function settings(theme: DesignObject): FlowDesignBlock {
  return { type: 'flowDesign', id: 'config', design: { id: 'config', kind: 'settings', theme } };
}

function box(id: string, library: DesignObject, children: DesignObject[] = []) {
  return { kind: 'box', id, library, children, layout: { mode: 'column' } };
}

function blocks(...children: DesignObject[]): FlowDesignBlock[] {
  return [
    {
      type: 'flowDesign',
      id: 'page',
      design: {
        kind: 'screen',
        id: 'page',
        root: { kind: 'box', id: 'root', layout: { mode: 'column' }, children },
      },
    },
    {
      type: 'flowDesign',
      id: 'note',
      design: {
        kind: 'annotation',
        id: 'note',
        screen: 'page',
        target: { owner: 'page', node: 'button' },
        name: '완료',
      },
    },
  ];
}

function frameDocument(frame: HTMLIFrameElement) {
  return new DOMParser().parseFromString(frame.srcdoc, 'text/html');
}

it('switches pinned and unpinned components together without changing their options or annotation', async () => {
  const nested = box('button', {
    component: 'wa-button',
    text: '완료',
    props: { size: 'xl', appearance: 'plain', variant: 'brand', loading: true },
  });
  const design = blocks({
    ...box('card', { ...homelab, component: 'wa-card', props: { orientation: 'horizontal' } }, [nested]),
    themeMode: 'hl-dark',
  });
  function Preview({ theme }: { theme: DesignObject }) {
    const [selected, select] = useState('');
    return (
      <>
        <DesignCanvasView
          blocks={[settings(theme), ...design]}
          screen="page"
          selection={{ owner: 'page', node: 'button' }}
          onActivate={() => select('이동')}
          onInfo={(address) => select(address.node)}
          assetUrl={() => ''}
        />
        <output>{selected}</output>
      </>
    );
  }

  const { container, rerender } = render(<Preview theme={homelabTheme} />);
  const before = frameDocument(await screen.findByTitle<HTMLIFrameElement>('Homelab 0.3.0 · 완료'));
  await screen.findByTitle('Homelab 0.3.0 · 카드');
  rerender(<Preview theme={minimalTheme} />);
  const after = frameDocument(await screen.findByTitle<HTMLIFrameElement>('Minimal 0.2.0 · 완료'));
  const card = frameDocument(await screen.findByTitle<HTMLIFrameElement>('Minimal 0.2.0 · 카드'));
  expect(screen.queryByTitle(/Homelab/)).toBeNull();
  expect(card.querySelector('wa-card[orientation="horizontal"]')).toBeTruthy();
  expect(after.querySelector('style')?.textContent).not.toBe(before.querySelector('style')?.textContent);
  for (const doc of [before, after]) {
    expect(doc.body.dataset.theme).toBe('dark');
    expect(
      doc.querySelector('wa-button[size="xl"][appearance="plain"][variant="brand"][loading]')?.textContent,
    ).toBe('완료');
  }
  const host = screen.getByRole('button', { name: '완료' });
  expect(host.classList.contains('is-selected')).toBe(true);
  fireEvent.click(host);
  expect(container.querySelector('output')?.textContent).toBe('button');
});

it('requires an explicit common theme for new components and never falls back from a bad theme to a pin', () => {
  const plain = { component: 'wa-button', text: '확인' };
  const view = (design: FlowDesignBlock[]) => (
    <DesignCanvasView blocks={design} screen="page" assetUrl={() => ''} />
  );
  const { rerender } = render(view(blocks(box('button', plain))));
  expect(screen.getByText(/컴포넌트 또는 속성을 찾을 수 없습니다/)).toBeTruthy();
  for (const theme of [
    homelab,
    minimal,
    { ...minimalTheme, version: '9.9.9' },
    { ...homelabTheme, url: '/' },
  ]) {
    rerender(view([settings(theme), ...blocks(box('button', button), box('new', plain))]));
    expect(screen.getAllByText(/컴포넌트 또는 속성을 찾을 수 없습니다/)).toHaveLength(2);
  }
  const invalid = [
    { ...plain, systemId: 'homelab' },
    { ...plain, version: '0.2.0' },
    { ...button, version: '9.9.9' },
    { ...plain, props: { onclick: 'payload()' } },
  ];
  rerender(view([settings(homelabTheme), ...blocks(...invalid.map((item, i) => box(String(i), item)))]));
  expect(screen.getAllByText(/컴포넌트 또는 속성을 찾을 수 없습니다/)).toHaveLength(invalid.length);
});

it('keeps each package in a passive sandbox and the selected annotation on the editable host', async () => {
  const design = blocks(
    box('button', {
      ...button,
      props: { appearance: 'plain', variant: 'brand', size: 's', disabled: false },
    }),
    {
      ...box('second', { ...minimal, component: 'wa-button', props: { pill: true }, text: '저장' }),
      themeMode: 'dark',
    },
  );
  function Preview() {
    const [activated, setActivated] = useState('');
    return (
      <>
        <DesignCanvasView
          blocks={design}
          screen="page"
          assetUrl={() => ''}
          selection={{ owner: 'page', node: 'button' }}
          onActivate={(address) => setActivated(address.node)}
        />
        <output>{activated}</output>
      </>
    );
  }
  const { container } = render(<Preview />);
  const frame = await screen.findByTitle<HTMLIFrameElement>('Homelab 0.2.0 · 편집 마치기');
  const second = await screen.findByTitle<HTMLIFrameElement>('Minimal 0.1.0 · 저장');
  expect(frame.getAttribute('sandbox')).toBe('allow-scripts');
  expect(frame.getAttribute('tabindex')).toBe('-1');
  expect(frame.style.pointerEvents).toBe('none');
  expect(frame.hasAttribute('inert')).toBe(true);
  expect(container.querySelector('wa-button')).toBeNull();
  const doc = frameDocument(frame);
  const meta = doc.querySelector('meta')?.content;
  expect(meta).toContain("default-src 'none'");
  expect(meta).toContain("form-action 'none'");
  expect(meta).toContain("connect-src 'none'");
  expect(meta).toContain(`script-src 'nonce-${doc.querySelector('script')?.nonce}'`);
  expect(doc.body.hasAttribute('inert')).toBe(true);
  expect(doc.querySelector('script[type="module"]')?.textContent).toContain('wa-button');
  expect(doc.querySelector('style')?.textContent).toContain('--hl-action');
  expect(
    doc.querySelector('wa-button[appearance="plain"][variant="brand"][size="s"]:not([disabled])')
      ?.textContent,
  ).toBe(button.text);
  const other = frameDocument(second);
  expect(doc.body.dataset.theme).toBe('light');
  expect(other.body.dataset.theme).toBe('dark');
  expect(other.querySelector('wa-button[pill]')?.textContent).toBe('저장');
  expect(other.querySelector('style')?.textContent).not.toBe(doc.querySelector('style')?.textContent);
  const host = screen.getByRole('button', { name: '완료' });
  expect(host.classList.contains('is-selected')).toBe(true);
  fireEvent.keyDown(host, { key: 'Enter' });
  expect(container.querySelector('output')?.textContent).toBe('button');
});

it('preserves untrusted text and attributes as data only', async () => {
  const text = '</wa-button><script>payload()</script><img src="https://example.org/">';
  const props = { placeholder: '"><form action="/submit">', value: '" onfocus="payload()' };
  render(
    <DesignCanvasView
      blocks={blocks(
        box('button', { ...button, text }),
        box('field', { ...homelab, component: 'wa-input', props }),
      )}
      screen="page"
      assetUrl={() => ''}
    />,
  );
  const first = frameDocument(await screen.findByTitle<HTMLIFrameElement>(/payload/));
  expect(first.querySelector('wa-button')?.textContent).toBe(text);
  expect(first.querySelectorAll('script')).toHaveLength(1);
  expect(first.querySelector('img')).toBeNull();
  const second = frameDocument(await screen.findByTitle<HTMLIFrameElement>(/한 줄 입력/));
  expect(second.querySelector('wa-input')?.getAttribute('placeholder')).toBe(props.placeholder);
  expect(second.querySelector('wa-input')?.getAttribute('value')).toBe(props.value);
  expect(second.querySelector('form, [onfocus]')).toBeNull();
});

it('rejects unavailable releases, components and properties without looking up an external resource', () => {
  const invalid: DesignObject[] = [
    { ...button, version: '9.9.9' },
    { ...button, url: 'https://example.org/widget.js' },
    { ...button, systemId: 'https://example.org' },
    { ...minimal, component: 'wa-card' },
    { ...button, component: 'constructor' },
    { ...button, props: { onclick: 'payload()' } },
    { ...button, props: { variant: 'other' } },
    { ...button, props: { disabled: 'false' } },
    { ...button, component: 'wa-input' },
  ];
  const { container } = render(
    <DesignCanvasView
      blocks={blocks(...invalid.map((item, i) => box(String(i), item)))}
      screen="page"
      assetUrl={() => ''}
    />,
  );
  expect(screen.getAllByText(/컴포넌트 또는 속성을 찾을 수 없습니다/)).toHaveLength(invalid.length);
  expect(container.querySelector('iframe')).toBeNull();
});

it('lays out editable children with package defaults while preserving authored layouts', async () => {
  const caption = { kind: 'text', id: 'label', text: '카드 설명' };
  const row = { ...homelab, component: 'hl-stack', props: { direction: 'row', gap: '16', wrap: true } };
  const layout = { mode: 'column', gap: 8 };
  const { container } = render(
    <DesignCanvasView
      blocks={blocks(
        box('stack', row, [caption]),
        box('grid', { ...homelab, component: 'hl-grid', props: { columns: '3' } }),
        box('cluster', { ...minimal, component: 'hl-cluster', props: { justify: 'between' } }),
        { ...box('explicit', row), layout },
      )}
      screen="page"
      assetUrl={() => ''}
    />,
  );
  await screen.findByTitle(/자동 줄바꿈/);
  const style = (id: string) => container.querySelector<HTMLElement>(`[data-design-node="${id}"]`)?.style;
  expect(screen.getByText('카드 설명').closest('[data-design-node="stack"]')).toBeTruthy();
  expect(style('stack')?.flexDirection).toBe('row');
  expect(style('stack')?.gap).toBe('16px');
  expect(style('stack')?.flexWrap).toBe('wrap');
  expect(style('grid')?.gridTemplateColumns).toContain('/ 3');
  expect(style('cluster')?.justifyContent).toBe('space-between');
  expect(style('explicit')?.flexDirection).toBe('column');
  expect(style('explicit')?.gap).toBe('8px');
});

it('only accepts the intrinsic height from the matching opaque sandbox and can shrink again', async () => {
  const first = {
    ...box('button', { ...button, props: { size: 'xl' } }),
    size: { y: { mode: 'fixed', px: 44 } },
  };
  render(
    <DesignCanvasView
      blocks={blocks(first, box('other', { ...button, text: '다른 버튼' }))}
      screen="page"
      assetUrl={() => ''}
    />,
  );
  const frame = await screen.findByTitle<HTMLIFrameElement>(/편집 마치기/);
  const other = await screen.findByTitle<HTMLIFrameElement>(/다른 버튼/);
  const layer = frame.parentElement;
  const source = frame.contentWindow;
  const token = frameDocument(frame).querySelector('script')?.nonce;
  const data = { type: 'design-height', token, height: 88 };
  const notify = (overrides: MessageEventInit = {}) =>
    fireEvent(window, new MessageEvent('message', { origin: 'null', source, data, ...overrides }));
  notify({ source: other.contentWindow });
  notify({ origin: 'https://example.org' });
  notify({ data: { ...data, token: 'other' } });
  notify({ data: { ...data, height: Infinity } });
  expect(layer?.style.minHeight).toBe('');
  notify();
  expect(layer?.style.minHeight).toBe('88px');
  expect(other.parentElement?.style.minHeight).toBe('44px');
  notify({ data: { ...data, height: 56 } });
  expect(layer?.style.minHeight).toBe('56px');
  expect(layer?.style.height).toBe('44px');
});
