export type Mark = 'picked' | 'exception' | 'commented' | 'filtered' | 'aim';

/** 한 요소에 표시가 겹쳐도 모두 보이게 테두리마다 다른 거리만큼 떨어뜨린다. */
const outsets: Readonly<Record<Mark, number>> = {
  aim: 0,
  filtered: 1,
  picked: 4,
  exception: 8,
  commented: 12,
};
const farthest = 12;
/** 이름표가 위쪽 테두리에 반쯤 걸치므로 화면 맨 위에서는 그만큼 내린다. */
const tagRoom = 6;
/** 고른 요소는 테두리가 굵어 이름표가 없어도 알 수 있다. */
const names: Readonly<Partial<Record<Mark, string>>> = {
  exception: '직접 그림',
  commented: '댓글',
  filtered: '걸러냄',
};

export interface Marked {
  readonly host: HTMLElement;
  readonly el: string;
  readonly mark: Mark;
}

/**
 * 앱이 붙이는 표시를 시안 밖의 [layer]에 그린다. 시안과 같은 Shadow DOM에 두면 부품의 스타일이 표시를 숨기거나
 * 디자인 시스템의 토큰이 표시의 색을 바꿀 수 있다.
 */
export function paintMarks(layer: HTMLElement, surface: HTMLElement, marked: readonly Marked[]): void {
  const zoom = surface.offsetWidth === 0 ? 1 : surface.getBoundingClientRect().width / surface.offsetWidth;
  const origin = layer.getBoundingClientRect();
  const bounds = surface.getBoundingClientRect();
  const edge = {
    left: (bounds.left - origin.left) / zoom,
    top: (bounds.top - origin.top) / zoom,
    width: Math.max(surface.offsetWidth, surface.scrollWidth),
    height: Math.max(surface.offsetHeight, surface.scrollHeight),
  };
  layer.replaceChildren(
    ...marked.map(({ host, el, mark }) => {
      const area = areaOf(host);
      const outset = outsets[mark];
      // 화면을 가득 채운 요소도 테두리가 잘리지 않게 안쪽으로 들인다.
      const inset = farthest - outset;
      const left = Math.max((area.left - origin.left) / zoom - outset, edge.left + inset);
      const top = Math.max((area.top - origin.top) / zoom - outset, edge.top + inset + tagRoom);
      const right = Math.min((area.right - origin.left) / zoom + outset, edge.left + edge.width - inset);
      const bottom = Math.min((area.bottom - origin.top) / zoom + outset, edge.top + edge.height - inset);
      const box = document.createElement('div');
      box.dataset.mark = mark;
      box.dataset.el = el;
      box.style.left = `${left}px`;
      box.style.top = `${top}px`;
      box.style.width = `${Math.max(0, right - left)}px`;
      box.style.height = `${Math.max(0, bottom - top)}px`;
      const name = names[mark];
      if (name !== undefined) {
        const tag = document.createElement('span');
        tag.textContent = name;
        box.append(tag);
      }
      return box;
    }),
  );
}

/** 상자를 만들지 않는 호스트는 그것을 담은 부품의 자리를 쓴다. */
function areaOf(host: HTMLElement): DOMRect {
  const area = host.getBoundingClientRect();
  const parent = host.parentElement;
  return area.width === 0 && area.height === 0 && parent?.localName === 'flow-part' ? areaOf(parent) : area;
}

/** 자리가 바뀔 수 있을 때마다 [repaint]를 부른다. 돌려준 함수를 부르면 그만둔다. */
export function watchPlaces(
  surface: HTMLElement,
  marked: readonly Marked[],
  repaint: () => void,
): () => void {
  let waiting = 0;
  const later = () => {
    window.cancelAnimationFrame(waiting);
    waiting = window.requestAnimationFrame(repaint);
  };
  const sizes = new ResizeObserver(later);
  sizes.observe(surface);
  const scrolled = new Set<Document | ShadowRoot>([document]);
  for (const { host } of marked) {
    sizes.observe(host);
    // 부품 안에서 일어난 스크롤은 Shadow DOM 밖으로 알려지지 않아 그 안에서 듣는다.
    for (let parent = host.parentElement; parent !== null; parent = parent.parentElement) {
      if (parent.shadowRoot !== null) scrolled.add(parent.shadowRoot);
    }
  }
  for (const root of scrolled) root.addEventListener('scroll', later, { capture: true, passive: true });
  return () => {
    window.cancelAnimationFrame(waiting);
    sizes.disconnect();
    for (const root of scrolled) root.removeEventListener('scroll', later, { capture: true });
  };
}
