export interface Viewport {
  readonly x: number;
  readonly y: number;
  readonly scale: number;
}

interface Size {
  readonly width: number;
  readonly height: number;
}

interface Point {
  readonly x: number;
  readonly y: number;
}

const MIN_SCALE = 0.2;
const MAX_SCALE = 2;
/** 이보다 작으면 이동을 읽을 수 없어 이름만 크게 그린다. */
export const readableScale = 0.5;
/** 이보다 작으면 이름도 들어가지 않아 종류의 모양만 그린다. */
export const nameScale = 0.3;

/** 언제나 그래프 전체가 보이게 맞춘다. 작은 그래프를 원래 크기보다 키우지는 않는다. */
export function fitted(pane: Size, graph: Size): Viewport {
  const scale = Math.min(1, pane.width / graph.width, pane.height / graph.height);
  return {
    scale,
    x: (pane.width - graph.width * scale) / 2,
    y: (pane.height - graph.height * scale) / 2,
  };
}

/** 한눈에 들어오게 맞추되, 이름도 읽을 수 없게 작아지면 [box] 둘레를 읽을 수 있는 크기로 보여 준다. */
export function framed(pane: Size, graph: Size, box: (Point & Size) | undefined): Viewport {
  const whole = fitted(pane, graph);
  if (whole.scale >= nameScale || box === undefined) return whole;
  return showing({ x: pane.width, y: pane.height, scale: 0.8 }, pane, box);
}

/** 배치가 바뀌어도 [before]에 있던 것이 화면의 같은 자리에 남게 한다. */
export function steadied(view: Viewport, before: Point, after: Point): Viewport {
  return panned(view, (before.x - after.x) * view.scale, (before.y - after.y) * view.scale);
}

/** [at]이 가리키는 자리를 그대로 두고 크기만 바꾼다. 전체 맞춤으로 더 작아져 있으면 거기서부터 키울 수 있다. */
export function zoomed(view: Viewport, factor: number, at: Point): Viewport {
  const smallest = Math.min(MIN_SCALE, view.scale);
  const scale = Math.min(MAX_SCALE, Math.max(smallest, view.scale * factor));
  const ratio = scale / view.scale;
  return { scale, x: at.x - (at.x - view.x) * ratio, y: at.y - (at.y - view.y) * ratio };
}

export function panned(view: Viewport, dx: number, dy: number): Viewport {
  return { ...view, x: view.x + dx, y: view.y + dy };
}

/** 상자가 다 보이지 않으면 가운데로 옮긴다. 이미 보이면 그대로 둔다. */
export function showing(view: Viewport, pane: Size, box: Point & Size): Viewport {
  const left = view.x + box.x * view.scale;
  const top = view.y + box.y * view.scale;
  const visible =
    left >= 0 &&
    top >= 0 &&
    left + box.width * view.scale <= pane.width &&
    top + box.height * view.scale <= pane.height;
  if (visible) return view;
  return {
    ...view,
    x: pane.width / 2 - (box.x + box.width / 2) * view.scale,
    y: pane.height / 2 - (box.y + Math.min(box.height, pane.height / view.scale) / 2) * view.scale,
  };
}
