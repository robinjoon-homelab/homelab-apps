/* 앱이 만드는 스타일시트. 에이전트가 쓴 값은 들어가지 않는다. 부품과 화면이 함께 쓰므로 한 번만 만든다. */

function once(css: string): () => CSSStyleSheet {
  let sheet: CSSStyleSheet | undefined;
  return () => {
    if (sheet === undefined) {
      sheet = new CSSStyleSheet();
      sheet.replaceSync(css);
    }
    return sheet;
  };
}

/** 부품 호스트의 기본값. 부품의 `:host` 규칙이 뒤에 와서 이긴다. */
export const hostSheet = once(`
  :host { display: block; }
  .flow-notice {
    display: inline-block; margin: 2px; padding: 1px 6px; border: 1px dashed currentColor; border-radius: 4px;
    font: 12px/1.5 system-ui, sans-serif; color: light-dark(#8a4e00, #ffbf71); background: light-dark(#fdf1d8, #3a2d0f);
  }
`);

export const pieceSheet = once(`
  :host { display: flex; flex-wrap: wrap; align-items: center; gap: 4px; }
  svg { flex: none; fill: none; stroke: currentColor; stroke-width: 1.5; stroke-linecap: round; stroke-linejoin: round; }
  img { max-width: 100%; }
  .text { white-space: pre-wrap; }
  .unreadable { padding: 2px 6px; border: 1px dashed currentColor; border-radius: 4px; font-size: 12px; overflow-wrap: anywhere; }
`);

/**
 * 시안을 담는 바깥 그릇. 앱의 글꼴과 색이 상속으로 들어오지 않게 모두 처음 값으로 되돌린다.
 * 표시선의 색은 앱의 토큰을 쓴다. 부품 CSS는 디자인 시스템에 있는 토큰만 부를 수 있어 앱의 토큰을 읽지 못한다.
 */
export const surfaceSheet = once(`
  :host { all: initial; display: block; font: 16px/1.5 system-ui, sans-serif; color: CanvasText; background: Canvas; }
  flow-part[data-leads] { cursor: pointer; }
  flow-part[data-mark~="exception"] { outline: 2px dashed var(--ui-warning-text); outline-offset: 2px; }
  flow-part[data-mark~="commented"] { outline: 2px dotted var(--ui-focus); outline-offset: 2px; }
  flow-part[data-mark~="picked"] { outline: 3px solid var(--ui-focus); outline-offset: 2px; }
  :host([data-picking]) flow-part { cursor: crosshair; }
  :host([data-picking]) flow-part:hover:not(:has(flow-part:hover)) { outline: 2px solid var(--ui-focus); outline-offset: 1px; }
`);
