import type { KeyboardEvent, PointerEvent, RefObject } from 'react';
import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import type { GraphLayout } from '../../../../domain/flow/layout';
import type { Viewport } from './viewport';
import { fitted, framed, panned, showing, steadied, zoomed } from './viewport';

const STEP = 60;
/** 이만큼도 움직이지 않았으면 끈 것이 아니라 누른 것이다. */
const PRESS = 4;

export interface GraphViewport {
  readonly pane: RefObject<HTMLDivElement | null>;
  readonly view: Viewport;
  readonly moving: boolean;
  readonly fit: () => void;
  readonly zoom: (factor: number) => void;
  /** 다음에 배치가 바뀔 때 이 카드가 화면의 같은 자리에 남게 한다. */
  readonly hold: (card: string) => void;
  /** 화면 밖의 카드에 초점이 갔다. */
  readonly focused: (card: string) => void;
  readonly size: () => { readonly width: number; readonly height: number };
  readonly handlers: {
    readonly onKeyDown: (event: KeyboardEvent) => void;
    readonly onPointerDown: (event: PointerEvent) => void;
    readonly onPointerMove: (event: PointerEvent) => void;
    readonly onPointerUp: (event: PointerEvent) => void;
    readonly onPointerCancel: (event: PointerEvent) => void;
  };
}

interface Press {
  readonly edge: string | undefined;
  readonly x: number;
  readonly y: number;
}

const boxOf = (layout: GraphLayout, id: string) => layout.cards.find(({ card }) => card.node.id === id);
const within = (element: HTMLElement | null) => ({
  width: element?.clientWidth ?? 0,
  height: element?.clientHeight ?? 0,
});

/**
 * 그래프를 어디서 얼마나 크게 볼지. [look]이 바뀌면 한눈에 들어오게 다시 맞추고, 그 밖의 까닭으로 배치가 바뀌면 보던
 * 자리를 지킨다.
 */
export function useGraphViewport(
  layout: GraphLayout,
  selected: string,
  look: string,
  onEdge: (edge: string) => void,
): GraphViewport {
  const pane = useRef<HTMLDivElement>(null);
  const [view, setView] = useState<Viewport>({ x: 0, y: 0, scale: 1 });
  const [moving, setMoving] = useState(false);
  const pointers = useRef(new Map<number, { readonly x: number; readonly y: number }>());
  const press = useRef<Press>(undefined);
  const held = useRef<string>(undefined);
  const last = useRef<{ readonly layout: GraphLayout; readonly look: string }>(undefined);

  const size = () => within(pane.current);
  const fit = () => setView(fitted(size(), layout));

  useLayoutEffect(() => {
    const own = within(pane.current);
    if (own.width === 0) return;
    const before = last.current;
    const steady = held.current;
    held.current = undefined;
    last.current = { layout, look };
    const box = boxOf(layout, selected);
    if (before === undefined || (before.look !== look && steady === undefined)) {
      setView(framed(own, layout, box));
      return;
    }
    const anchor = steady ?? box?.card.group ?? selected;
    const [from, to] = [boxOf(before.layout, anchor), boxOf(layout, anchor)];
    setView((current) => {
      const kept = from === undefined || to === undefined ? current : steadied(current, from, to);
      return box === undefined || steady !== undefined ? kept : showing(kept, own, box);
    });
  }, [layout, selected, look]);

  useEffect(() => {
    const element = pane.current;
    if (element === null) return;
    // React의 wheel은 수동 처리기라 화면이 함께 움직이는 것을 막지 못한다.
    const wheel = (event: WheelEvent) => {
      event.preventDefault();
      const bounds = element.getBoundingClientRect();
      const at = { x: event.clientX - bounds.left, y: event.clientY - bounds.top };
      setView((current) =>
        event.ctrlKey || event.metaKey
          ? zoomed(current, Math.exp(-event.deltaY * 0.01), at)
          : panned(current, -event.deltaX, -event.deltaY),
      );
    };
    element.addEventListener('wheel', wheel, { passive: false });
    return () => element.removeEventListener('wheel', wheel);
  }, []);

  const zoom = (factor: number) => {
    const { width, height } = size();
    setView((current) => zoomed(current, factor, { x: width / 2, y: height / 2 }));
  };

  // 이름을 읽을 수 없는 배율을 지나면 카드의 버튼이 새로 만들어진다. 키보드로 줄이던 사람의 초점을 그 카드에 돌려준다.
  const keyedNode = useRef<string>(undefined);
  useLayoutEffect(() => {
    const id = keyedNode.current;
    keyedNode.current = undefined;
    if (id !== undefined) refocus(pane.current, id);
  });

  const onKeyDown = (event: KeyboardEvent) => {
    if (event.ctrlKey || event.metaKey || event.altKey) return;
    keyedNode.current = (event.target as Element).closest<HTMLElement>('.graph-node')?.dataset.node;
    const moves: Record<string, () => void> = {
      ArrowLeft: () => setView((current) => panned(current, STEP, 0)),
      ArrowRight: () => setView((current) => panned(current, -STEP, 0)),
      ArrowUp: () => setView((current) => panned(current, 0, STEP)),
      ArrowDown: () => setView((current) => panned(current, 0, -STEP)),
      '+': () => zoom(1.25),
      '=': () => zoom(1.25),
      '-': () => zoom(0.8),
      '0': fit,
    };
    const move = moves[event.key];
    if (move === undefined) return;
    event.preventDefault();
    move();
  };

  const onPointerDown = (event: PointerEvent) => {
    const target = event.target as Element;
    if (event.button !== 0 || target.closest('button') !== null) return;
    const edge = target.closest<SVGElement>('[data-edge]')?.dataset.edge;
    press.current = { edge, x: event.clientX, y: event.clientY };
    pointers.current.set(event.pointerId, { x: event.clientX, y: event.clientY });
    event.currentTarget.setPointerCapture(event.pointerId);
    setMoving(true);
  };

  const onPointerMove = (event: PointerEvent) => {
    const before = pointers.current.get(event.pointerId);
    if (before === undefined) return;
    const now = { x: event.clientX, y: event.clientY };
    pointers.current.set(event.pointerId, now);
    const other = [...pointers.current].find(([id]) => id !== event.pointerId)?.[1];
    if (other === undefined) {
      setView((current) => panned(current, now.x - before.x, now.y - before.y));
      return;
    }
    press.current = undefined;
    const bounds = event.currentTarget.getBoundingClientRect();
    const middle = { x: (now.x + other.x) / 2 - bounds.left, y: (now.y + other.y) / 2 - bounds.top };
    const spread = (point: { x: number; y: number }) => Math.hypot(point.x - other.x, point.y - other.y) || 1;
    setView((current) => zoomed(current, spread(now) / spread(before), middle));
  };

  const release = (event: PointerEvent) => {
    pointers.current.delete(event.pointerId);
    setMoving(pointers.current.size > 0);
  };

  /** 선을 누르면 포인터를 붙잡은 그래프 칸이 click을 받는다. 그래서 누르기 시작한 선을 기억했다가 손을 뗄 때 연다. */
  const onPointerUp = (event: PointerEvent) => {
    release(event);
    const start = press.current;
    press.current = undefined;
    if (start?.edge === undefined) return;
    if (Math.hypot(event.clientX - start.x, event.clientY - start.y) < PRESS) onEdge(start.edge);
  };

  /** 화면 밖의 카드에 초점이 가면 브라우저가 안쪽을 밀어 자리가 어긋난다. 직접 옮기고 되돌린다. */
  const focused = (id: string) => {
    if (pane.current !== null) {
      pane.current.scrollLeft = 0;
      pane.current.scrollTop = 0;
    }
    const box = boxOf(layout, id);
    if (box !== undefined) setView((current) => showing(current, size(), box));
  };

  return {
    pane,
    view,
    moving,
    fit,
    zoom,
    hold: (card) => {
      held.current = card;
    },
    focused,
    size,
    handlers: { onKeyDown, onPointerDown, onPointerMove, onPointerUp, onPointerCancel: release },
  };
}

/** 초점이 있던 버튼이 사라졌으면 그 카드로 초점을 돌려준다. 카드도 없으면 그래프 칸으로 보낸다. */
export function refocus(pane: HTMLElement | null, card: string): void {
  if (document.activeElement !== document.body) return;
  const found = [...(pane?.querySelectorAll<HTMLElement>('.graph-node') ?? [])].find(
    (candidate) => candidate.dataset.node === card,
  );
  (found?.querySelector('button') ?? pane)?.focus({ preventScroll: true });
}
