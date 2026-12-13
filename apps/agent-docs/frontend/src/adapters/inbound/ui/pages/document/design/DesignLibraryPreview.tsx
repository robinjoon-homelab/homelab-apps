import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { isDesignObject, type DesignObject } from '../../../../../../domain/document/designBlock';
import { type DesignPreview, loadDesignSystem } from './designSystemCatalog';

type Bundle = Awaited<ReturnType<typeof loadDesignSystem>> & { nonce: string };

// The editor owns child layers and their addresses. Mirror the library's layout on their host.
export function libraryLayout(
  { component, props }: DesignPreview,
  layout: DesignObject,
): DesignObject | undefined {
  // v4 boxes require a layout, and the palette inserts a plain column by default.
  if (layout.mode && (layout.mode !== 'column' || Object.keys(layout).length > 1)) return;
  const gap = Number(props.gap ?? 12);
  if (component === 'hl-stack') {
    return {
      mode: props.direction ?? 'column',
      gap,
      wrap: props.wrap === true,
      align: props.align ?? 'stretch',
    };
  }
  if (component === 'hl-cluster') {
    return { mode: 'row', gap, wrap: true, align: 'center', justify: props.justify ?? 'start' };
  }
  if (component === 'hl-grid') return { mode: 'grid', gap };
}

export function libraryColumns(layout: DesignObject, { props }: DesignPreview) {
  const gap = Number(layout.gap);
  const count = Number(props.columns ?? 2);
  const cell = `calc((100% + ${gap}px) / ${count} - ${gap}px)`;
  return `repeat(auto-fit, minmax(min(100%, max(14rem, ${cell})), 1fr))`;
}

function previewDocument(preview: DesignPreview, { js, css, nonce }: Bundle, dark: boolean) {
  // Serialize attributes and text in a detached document without the editor's custom elements.
  const element = document.implementation.createHTMLDocument().createElement(preview.component);
  for (const [name, value] of Object.entries(preview.props)) {
    if (typeof value === 'boolean') element.toggleAttribute(name, value);
    if (typeof value === 'string') element.setAttribute(name, value);
  }
  element.textContent = preview.text;
  const container = preview.definition.content === 'children';
  // Measure the intrinsic grid row, not the viewport: a shorter label must be able to shrink again.
  const measure = container
    ? ''
    : `
new ResizeObserver(([entry]) => parent.postMessage({
  type: 'design-height', token: '${nonce}', height: Math.ceil(entry.contentRect.height)
}, '*')).observe(document.body);`;
  const policy = `default-src 'none'; script-src 'nonce-${nonce}'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; connect-src 'none'; frame-src 'none'`;
  return `<!doctype html><html lang="ko"><head>
<meta http-equiv="Content-Security-Policy" content="${policy}">
<style>${css.replace(/<\/style/gi, '<\\/style')}
html { display:grid; min-height:100vh; align-items:center; overflow:hidden; }
body.hl-theme { margin:0; height:${container ? '100vh' : 'auto'}; min-width:0; background:transparent; }
</style>
<script type="module" nonce="${nonce}">${js.replace(/<\/script/gi, '<\\/script')}
;${measure}</script>
</head><body class="hl-theme hl-preview-node" data-theme="${dark ? 'dark' : 'light'}" inert>${element.outerHTML}</body></html>`;
}

export function DesignLibraryPreview({
  preview,
  dark,
  onHeight,
}: {
  preview: DesignPreview;
  dark: boolean;
  onHeight: (height: number) => void;
}) {
  const frame = useRef<HTMLIFrameElement>(null);
  const { system } = preview;
  const [bundle, setBundle] = useState<Bundle | null>();
  useEffect(() => {
    let active = true;
    void loadDesignSystem(system).then(
      (assets) => {
        if (active)
          setBundle({
            ...assets,
            nonce: btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(16)))),
          });
      },
      () => {
        if (active) setBundle(null);
      },
    );
    return () => {
      active = false;
    };
  }, [system]);
  useLayoutEffect(() => {
    const iframe = frame.current;
    if (!bundle || !iframe || preview.definition.content === 'children') return;
    const token = bundle.nonce;
    function receive(event: MessageEvent<unknown>) {
      if (event.origin !== 'null' || !event.source || event.source !== iframe?.contentWindow) return;
      const data = event.data;
      if (!isDesignObject(data) || data.type !== 'design-height' || data.token !== token) return;
      if (typeof data.height === 'number' && Number.isSafeInteger(data.height) && data.height > 0)
        onHeight(data.height);
    }
    window.addEventListener('message', receive);
    return () => window.removeEventListener('message', receive);
  }, [bundle, onHeight, preview.definition.content]);
  if (bundle === undefined) return null;
  if (!bundle) return <span className="design-canvas-fallback">디자인 시스템을 불러올 수 없습니다.</span>;
  return (
    <iframe
      ref={frame}
      sandbox="allow-scripts"
      inert
      tabIndex={-1}
      aria-hidden="true"
      title={`${system.label} ${system.version} · ${preview.caption}`}
      style={{
        position: 'absolute',
        inset: 0,
        width: '100%',
        height: '100%',
        border: 0,
        pointerEvents: 'none',
      }}
      srcDoc={previewDocument(preview, bundle, dark)}
    />
  );
}
