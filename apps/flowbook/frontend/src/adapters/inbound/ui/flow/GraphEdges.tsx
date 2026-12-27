import type { GraphLayout, PlacedEdge } from '../../../../domain/flow/layout';
import { triggers } from '../../../../domain/flow/words';
import type { Trigger } from '../../../../domain/flow/flow';

/** 이동을 일으키는 쪽을 선의 모양으로 구별한다. */
export function GraphEdges({
  layout,
  selected,
  via,
}: {
  readonly layout: GraphLayout;
  readonly selected: string;
  readonly via: string | undefined;
}) {
  const strength = (edge: PlacedEdge) => {
    if (edge.transition.id === via && edge.to === selected) return 'via';
    return edge.from === selected || edge.to === selected ? 'near' : 'far';
  };
  // 강조한 선이 다른 선 위에 오도록 나중에 그린다.
  const order = { far: 0, near: 1, via: 2 } as const;
  const edges = layout.edges.toSorted((a, b) => order[strength(a)] - order[strength(b)]);
  return (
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
        <path
          key={`${edge.from}/${edge.transition.id}`}
          d={edge.path}
          data-by={edge.transition.by}
          className={`edge ${strength(edge)}`}
          markerEnd={`url(#arrow-${strength(edge)})`}
        />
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
