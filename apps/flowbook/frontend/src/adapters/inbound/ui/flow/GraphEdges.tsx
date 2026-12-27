import type { GraphLayout, PlacedEdge } from '../../../../domain/flow/layout';
import { triggerOf } from '../../../../domain/flow/layout';
import { triggers } from '../../../../domain/flow/words';
import type { Trigger } from '../../../../domain/flow/flow';

/** 선 하나를 가리키는 이름. ID에는 빈칸이 없다. */
export const edgeKey = (from: string, to: string) => `${from} ${to}`;

/** 지금 자리로 오게 한 이동. 상태에서 주인 화면의 이동을 썼을 수 있어 나온 노드의 후보가 둘일 수 있다. */
export interface Came {
  readonly via: string;
  readonly from: readonly string[];
}

type Strength = 'far' | 'near' | 'via';
// 강조한 선이 다른 선 위에 오도록 나중에 그린다.
const order: Readonly<Record<Strength, number>> = { far: 0, near: 1, via: 2 };
const badgeSize = { width: 22, height: 18 };

/** 이동을 일으키는 쪽을 선의 모양으로 구별한다. */
export function GraphEdges({
  layout,
  selected,
  came,
  route,
  shown,
}: {
  readonly layout: GraphLayout;
  readonly selected: string;
  readonly came: Came | undefined;
  /** 길 하나만 보고 있다. */
  readonly route: boolean;
  /** 아래에 이름을 펼쳐 보고 있는 선. */
  readonly shown: string | undefined;
}) {
  const strength = (edge: PlacedEdge): Strength => {
    const { link, from } = edge;
    const followed = link.moves.some(
      (move) =>
        move.transition.id === came?.via &&
        move.transition.to === selected &&
        came.from.includes(move.from.id),
    );
    if (followed || edgeKey(from, link.to) === shown) return 'via';
    return route || from === selected || link.to === selected ? 'near' : 'far';
  };
  const edges = layout.edges
    .map((edge) => ({ ...edge, key: edgeKey(edge.from, edge.link.to), strength: strength(edge) }))
    .toSorted((a, b) => order[a.strength] - order[b.strength]);
  return (
    // 선을 누르는 일은 카드의 이동 줄로도 할 수 있어 화면 낭독기에는 알리지 않는다.
    <svg className="graph-edges" width={layout.width} height={layout.height} aria-hidden="true">
      <defs>
        {(['far', 'near', 'via'] as const).map((kind) => (
          <marker
            key={kind}
            id={`arrow-${kind}`}
            viewBox="0 0 8 8"
            refX="7"
            refY="4"
            markerWidth="8"
            markerHeight="8"
            orient="auto"
            markerUnits="userSpaceOnUse"
          >
            <path d="M0 0L8 4L0 8z" className={`arrow ${kind}`} />
          </marker>
        ))}
      </defs>
      {edges.map((edge) => (
        <g key={edge.key} data-edge={edge.key}>
          <path className="edge-reach" d={edge.path} />
          <path
            d={edge.path}
            data-by={triggerOf(edge.link)}
            className={`edge ${edge.strength}`}
            markerEnd={`url(#arrow-${edge.strength})`}
          />
        </g>
      ))}
      {edges
        .filter((edge) => edge.link.moves.length > 1)
        .map((edge) => (
          <g key={edge.key} data-edge={edge.key} className={`edge-count ${edge.strength}`}>
            <rect
              x={edge.start.x - badgeSize.width / 2}
              y={edge.start.y - badgeSize.height / 2}
              rx={badgeSize.height / 2}
              {...badgeSize}
            />
            <text x={edge.start.x} y={edge.start.y}>
              {edge.link.moves.length}
            </text>
          </g>
        ))}
    </svg>
  );
}

export function GraphLegend() {
  return (
    <p className="graph-legend" aria-hidden="true">
      {(Object.keys(triggers) as Trigger[]).map((by) => (
        <span key={by}>
          <svg width="26" height="8">
            <path d="M0 4H26" data-by={by} className="edge near" />
          </svg>
          {triggers[by]}
        </span>
      ))}
    </p>
  );
}
