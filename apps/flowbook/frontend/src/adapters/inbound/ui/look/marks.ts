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

interface Box {
  readonly mark: Mark;
  readonly el: string;
  readonly left: number;
  readonly top: number;
  readonly width: number;
  readonly height: number;
}

/**
 * 앱이 붙이는 표시를 시안 밖의 [layer]에 그리고, 멈출 때까지 요소를 따라가게 한다. 시안과 같은 Shadow DOM에 두면
 * 부품의 스타일이 표시를 숨기거나 디자인 시스템의 토큰이 표시의 색을 바꿀 수 있다.
 *
 * 표시한 요소는 앞의 그림이 늦게 뜨거나, 입력칸이 늘어나거나, 부품 안에서 스크롤해도 밀린다. 제 크기는 그대로라
 * ResizeObserver로는 알 수 없어서 프레임마다 자리를 읽고 달라졌을 때만 다시 그린다. 표시가 없으면 돌지 않는다.
 */
export function followMarks(
  layer: HTMLElement,
  surface: HTMLElement,
  marked: () => readonly Marked[],
): () => void {
  let frame = 0;
  let painted: readonly Box[] = [];
  const step = () => {
    const boxes = boxesOf(layer, surface, marked());
    if (boxes.length !== painted.length || boxes.some((box, index) => !sameBox(box, painted[index]))) {
      layer.replaceChildren(...boxes.map(paint));
      painted = boxes;
    }
    frame = window.requestAnimationFrame(step);
  };
  layer.replaceChildren();
  step();
  return () => window.cancelAnimationFrame(frame);
}

function sameBox(a: Box, b: Box | undefined): boolean {
  return (
    b !== undefined &&
    a.mark === b.mark &&
    a.el === b.el &&
    a.left === b.left &&
    a.top === b.top &&
    a.width === b.width &&
    a.height === b.height
  );
}

function boxesOf(layer: HTMLElement, surface: HTMLElement, marked: readonly Marked[]): readonly Box[] {
  if (marked.length === 0) return [];
  const bounds = surface.getBoundingClientRect();
  const zoom = surface.offsetWidth === 0 ? 1 : bounds.width / surface.offsetWidth;
  const origin = layer.getBoundingClientRect();
  const edge = {
    left: (bounds.left - origin.left) / zoom,
    top: (bounds.top - origin.top) / zoom,
    width: Math.max(surface.offsetWidth, surface.scrollWidth),
    height: Math.max(surface.offsetHeight, surface.scrollHeight),
  };
  return marked.map(({ host, el, mark }) => {
    const area = areaOf(host);
    const outset = outsets[mark];
    // 화면을 가득 채운 요소도 테두리가 잘리지 않게 안쪽으로 들인다.
    const inset = farthest - outset;
    const left = Math.max((area.left - origin.left) / zoom - outset, edge.left + inset);
    const top = Math.max((area.top - origin.top) / zoom - outset, edge.top + inset + tagRoom);
    const right = Math.min((area.right - origin.left) / zoom + outset, edge.left + edge.width - inset);
    const bottom = Math.min((area.bottom - origin.top) / zoom + outset, edge.top + edge.height - inset);
    return { mark, el, left, top, width: Math.max(0, right - left), height: Math.max(0, bottom - top) };
  });
}

function paint({ mark, el, left, top, width, height }: Box): HTMLElement {
  const box = document.createElement('div');
  box.dataset.mark = mark;
  box.dataset.el = el;
  box.style.left = `${left}px`;
  box.style.top = `${top}px`;
  box.style.width = `${width}px`;
  box.style.height = `${height}px`;
  const name = names[mark];
  if (name !== undefined) {
    const tag = document.createElement('span');
    tag.textContent = name;
    box.append(tag);
  }
  return box;
}

/** 상자를 만들지 않는 호스트는 그것을 담은 부품의 자리를 쓴다. */
function areaOf(host: HTMLElement): DOMRect {
  const area = host.getBoundingClientRect();
  const parent = host.parentElement;
  return area.width === 0 && area.height === 0 && parent?.localName === 'flow-part' ? areaOf(parent) : area;
}
