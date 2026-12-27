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

/**
 * 부품 호스트의 기본값. 부품의 `:host` 규칙이 뒤에 와서 이긴다. 비활성 버튼은 브라우저가 클릭을 알리지 않으므로,
 * 요소를 고르는 동안에는 클릭이 호스트로 지나가게 한다.
 */
export const hostSheet = once(`
  :host { display: block; }
  :disabled { pointer-events: var(--flow-disabled-hit, auto); }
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
 * 고른 요소나 예외의 표시는 여기서 그리지 않는다. 디자인 시스템의 토큰이 앱의 변수를 덮을 수 있기 때문이다(marks.ts).
 * 초점 테두리도 같은 이유로 시스템 색을 쓴다.
 */
export const surfaceSheet = once(`
  :host { all: initial; display: block; font: 16px/1.5 system-ui, sans-serif; color: CanvasText; background: Canvas; }
  flow-part[data-leads] { cursor: pointer; }
  flow-part:focus-visible { outline: 3px solid Highlight; outline-offset: 2px; }
  :host([data-picking]) { --flow-disabled-hit: none; }
  :host([data-picking]) flow-part { cursor: crosshair; }
`);
