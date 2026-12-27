import type { KeyboardEvent, PointerEvent } from 'react';
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import type { Flow } from '../../../../domain/flow/flow';
import type { PlacedNode } from '../../../../domain/flow/layout';
import { layOut } from '../../../../domain/flow/layout';
import type { NotedFinding } from '../../../../domain/flow/review';
import { describePlace, explain, findingsAt, kindName } from '../../../../domain/flow/words';
import { Icon } from '../common/Icon';
import { FindingBadge } from './FindingBadge';
import { GraphEdges, GraphLegend } from './GraphEdges';
import { GraphNode } from './GraphNode';
import type { Viewport } from './viewport';
import { fitted, panned, readableScale, showing, zoomed } from './viewport';

const STEP = 60;

export interface GraphViewProps {
  readonly flow: Flow;
  readonly findings: readonly NotedFinding[];
  readonly selected: string;
  /** 지금 자리로 오게 한 이동. */
  readonly via: string | undefined;
  readonly comments: ReadonlyMap<string, number>;
  readonly onOpen: (node: string) => void;
}

export function GraphView({ flow, findings, selected, via, comments, onOpen }: GraphViewProps) {
  const layout = useMemo(() => layOut(flow), [flow]);
  const pane = useRef<HTMLDivElement>(null);
  const [view, setView] = useState<Viewport>({ x: 0, y: 0, scale: 1 });
  const [moving, setMoving] = useState(false);
  const [reason, setReason] = useState<{ readonly node: string; readonly inner?: string }>();
  const [hint, setHint] = useState<{ readonly name: string; readonly x: number; readonly y: number }>();
  const pointers = useRef(new Map<number, { readonly x: number; readonly y: number }>());
  const box = layout.nodes.find((placed) => placed.node.id === selected);
  const opened = useRef(false);

  const simple = view.scale < readableScale;

  const size = () => ({ width: pane.current?.clientWidth ?? 0, height: pane.current?.clientHeight ?? 0 });
  const fit = () => setView(fitted(size(), layout));

  // 처음에는 전체를 보여 주되, 너무 작아 읽을 수 없으면 고른 노드 둘레를 읽을 수 있는 크기로 보여 준다.
  useLayoutEffect(() => {
    const own = { width: pane.current?.clientWidth ?? 0, height: pane.current?.clientHeight ?? 0 };
    if (own.width === 0) return;
    setView((current) => {
      if (opened.current) return box === undefined ? current : showing(current, own, box);
      opened.current = true;
      const whole = fitted(own, layout);
      if (whole.scale >= readableScale || box === undefined) return whole;
      return showing({ x: own.width, y: own.height, scale: 0.8 }, own, box);
    });
  }, [layout, box]);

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

  // 이름을 읽을 수 없는 배율을 지나면 노드의 버튼이 새로 만들어진다. 키보드로 줄이던 사람의 초점을 그 노드에 돌려준다.
  const keyedNode = useRef<string>(undefined);
  useLayoutEffect(() => {
    const id = keyedNode.current;
    keyedNode.current = undefined;
    if (id === undefined || document.activeElement !== document.body) return;
    const node = [...(pane.current?.querySelectorAll<HTMLElement>('.graph-node') ?? [])].find(
      (candidate) => candidate.dataset.node === id,
    );
    (node?.querySelector('button') ?? pane.current)?.focus({ preventScroll: true });
  });

  const keyed = (event: KeyboardEvent) => {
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

  const down = (event: PointerEvent) => {
    if (event.button !== 0 || (event.target as Element).closest('button') !== null) return;
    pointers.current.set(event.pointerId, { x: event.clientX, y: event.clientY });
    event.currentTarget.setPointerCapture(event.pointerId);
    setMoving(true);
  };

  const moved = (event: PointerEvent) => {
    const before = pointers.current.get(event.pointerId);
    if (before === undefined) return;
    const now = { x: event.clientX, y: event.clientY };
    pointers.current.set(event.pointerId, now);
    const other = [...pointers.current].find(([id]) => id !== event.pointerId)?.[1];
    if (other === undefined) {
      setView((current) => panned(current, now.x - before.x, now.y - before.y));
      return;
    }
    const bounds = event.currentTarget.getBoundingClientRect();
    const middle = { x: (now.x + other.x) / 2 - bounds.left, y: (now.y + other.y) / 2 - bounds.top };
    const spread = (point: { x: number; y: number }) => Math.hypot(point.x - other.x, point.y - other.y) || 1;
    setView((current) => zoomed(current, spread(now) / spread(before), middle));
  };

  const up = (event: PointerEvent) => {
    pointers.current.delete(event.pointerId);
    setMoving(pointers.current.size > 0);
  };

  /** 화면 밖의 노드에 초점이 가면 브라우저가 안쪽을 밀어 자리가 어긋난다. 직접 옮기고 되돌린다. */
  const focused = (placed: PlacedNode) => {
    if (pane.current !== null) {
      pane.current.scrollLeft = 0;
      pane.current.scrollTop = 0;
    }
    setView((current) => showing(current, size(), placed));
  };

  /** 간단한 모양에는 이름이 없다. 가리키거나 초점이 가면 칸 밖으로 나가지 않는 자리에 읽을 크기로 보인다. */
  const hinted = ({ node, x, y, height }: PlacedNode) =>
    setHint({
      name: `${kindName(node)}: ${node.name}`,
      x: Math.max(8, Math.min(size().width - 268, view.x + x * view.scale)),
      y: Math.max(8, Math.min(size().height - 60, view.y + (y + height) * view.scale + 6)),
    });

  return (
    <section className="graph" aria-label="흐름 그래프">
      <div className="graph-tools">
        <span className="tool-group" role="group" aria-label="그래프 크기">
          <button
            type="button"
            className="plain square"
            aria-label="축소"
            title="축소 (-)"
            onClick={() => zoom(0.8)}
          >
            <Icon name="minus" />
          </button>
          <output aria-label="배율">{Math.round(view.scale * 100)}%</output>
          <button
            type="button"
            className="plain square"
            aria-label="확대"
            title="확대 (+)"
            onClick={() => zoom(1.25)}
          >
            <Icon name="plus" />
          </button>
          <button type="button" className="plain" title="전체 맞춤 (0)" onClick={fit}>
            <Icon name="fit" />
            전체
          </button>
        </span>
      </div>
      <div
        ref={pane}
        className="graph-pane"
        data-moving={moving ? '' : undefined}
        role="group"
        aria-label="그래프. 방향키로 옮기고 더하기와 빼기로 크기를 바꿉니다."
        tabIndex={0}
        onKeyDown={keyed}
        onPointerDown={down}
        onPointerMove={moved}
        onPointerUp={up}
        onPointerCancel={up}
      >
        <div
          className="graph-content"
          data-simple={simple ? '' : undefined}
          style={{
            width: layout.width,
            height: layout.height,
            transform: `translate(${view.x}px, ${view.y}px) scale(${view.scale})`,
          }}
        >
          {layout.groups.map((group) => (
            <div
              key={group.screen}
              className="graph-group"
              style={{ left: group.x, top: group.y, width: group.width, height: group.height }}
            />
          ))}
          <GraphEdges layout={layout} selected={selected} via={via} />
          {layout.nodes.map((placed) => (
            <GraphNode
              key={placed.node.id}
              placed={placed}
              flow={flow}
              simple={simple}
              selected={placed.node.id === selected}
              findings={findingsAt(findings, placed.node.id)}
              comments={comments.get(placed.node.id) ?? 0}
              onOpen={onOpen}
              onReason={(inner) => setReason({ node: placed.node.id, inner })}
              onFocus={() => focused(placed)}
              onHint={(shown) => (shown ? hinted(placed) : setHint(undefined))}
            />
          ))}
        </div>
        {simple && hint !== undefined && (
          <span className="graph-hint" style={{ left: hint.x, top: hint.y }}>
            {hint.name}
          </span>
        )}
        {layout.nodes.length === 0 && <p className="message quiet">아직 그래프에 노드가 없습니다.</p>}
      </div>
      {reason !== undefined && (
        <Reasons
          flow={flow}
          findings={findingsAt(findings, reason.node, reason.inner)}
          onClose={() => setReason(undefined)}
        />
      )}
      <GraphLegend />
    </section>
  );
}

/** 누른 표시의 이유. 그래프를 가리지 않게 아래에 붙인다. */
function Reasons({
  flow,
  findings,
  onClose,
}: {
  readonly flow: Flow;
  readonly findings: readonly NotedFinding[];
  readonly onClose: () => void;
}) {
  if (findings.length === 0) return null;
  return (
    <div className="graph-reasons" role="status">
      <ul>
        {findings.map((finding, index) => (
          <li key={index}>
            <FindingBadge kind={finding.kind} /> <strong>{describePlace(finding, flow)}</strong>{' '}
            {explain(finding, flow)}
          </li>
        ))}
      </ul>
      <button type="button" className="plain square" aria-label="이유 닫기" onClick={onClose}>
        <Icon name="close" />
      </button>
    </div>
  );
}
