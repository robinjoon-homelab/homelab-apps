import type { Finding, Flow, NodeKind, Opening, Transition, Trigger } from '../../../../domain/flow/flow';
import { nodeOf } from '../../../../domain/flow/flow';
import type { PlacedNode } from '../../../../domain/flow/layout';
import { headHeight, rowHeight } from '../../../../domain/flow/layout';
import {
  findingsAt,
  kindName,
  nodeName,
  openings,
  outcomes,
  transitionLabel,
  triggers,
} from '../../../../domain/flow/words';
import type { IconName } from '../common/Icon';
import { Icon } from '../common/Icon';

export const kindIcons: Readonly<Record<NodeKind, IconName>> = {
  START: 'start',
  SCREEN: 'screen',
  STATE: 'state',
  DECISION: 'decision',
  PROCESS: 'process',
  EXTERNAL: 'external',
  END: 'end',
};

export const triggerIcons: Readonly<Record<Trigger, IconName>> = {
  USER: 'user',
  SYSTEM: 'system',
  TIME: 'time',
  EXTERNAL: 'external',
};

export const openingIcons: Readonly<Partial<Record<Opening, IconName>>> = {
  POPUP: 'popup',
  SHEET: 'sheet',
  CLOSE: 'close',
  IN_PLACE: 'inPlace',
  NEW_WINDOW: 'external',
};

export function GraphNode({
  placed: { node, x, y, width, height },
  flow,
  selected,
  findings,
  comments,
  onOpen,
  onReason,
  onFocus,
}: {
  readonly placed: PlacedNode;
  readonly flow: Flow;
  readonly selected: boolean;
  readonly findings: readonly Finding[];
  readonly comments: number;
  readonly onOpen: (node: string) => void;
  readonly onReason: (inner?: string) => void;
  readonly onFocus: () => void;
}) {
  return (
    <div
      className="graph-node"
      data-kind={node.kind}
      data-selected={selected ? '' : undefined}
      style={{ left: x, top: y, width, height }}
    >
      <div className="graph-head" style={{ height: headHeight }}>
        <button
          type="button"
          className="graph-name"
          aria-current={selected ? 'true' : undefined}
          aria-label={`${kindName(node)}, ${node.name}`}
          onClick={() => onOpen(node.id)}
          onFocus={onFocus}
        >
          <span className="graph-kind">
            <Icon name={kindIcons[node.kind]} size={13} />
            {kindName(node)}
          </span>
          <strong>{node.name}</strong>
        </button>
        {comments > 0 && (
          <span className="graph-comments" title={`해결하지 않은 댓글 ${comments}개`}>
            <Icon name="comment" size={13} />
            {comments}
          </span>
        )}
        <GapButton count={findings.length} what={node.name} onClick={() => onReason()} />
      </div>
      {node.go.length > 0 && (
        <ul>
          {node.go.map((transition) => (
            <TransitionRow
              key={transition.id}
              transition={transition}
              flow={flow}
              findings={findingsAt(findings, node.id, transition.id)}
              onOpen={onOpen}
              onReason={onReason}
              onFocus={onFocus}
            />
          ))}
        </ul>
      )}
    </div>
  );
}

function TransitionRow({
  transition,
  flow,
  findings,
  onOpen,
  onReason,
  onFocus,
}: {
  readonly transition: Transition;
  readonly flow: Flow;
  readonly findings: readonly Finding[];
  readonly onOpen: (node: string) => void;
  readonly onReason: (inner?: string) => void;
  readonly onFocus: () => void;
}) {
  const target = nodeOf(flow, transition.to);
  const opening = openingIcons[transition.open];
  const outcome = transition.on === 'NEXT' ? undefined : outcomes[transition.on];
  const label = transitionLabel(transition);
  const words = [
    triggers[transition.by],
    outcome,
    label,
    transition.open === 'PAGE' ? undefined : openings[transition.open],
    `도착: ${nodeName(flow, transition.to)}`,
  ];
  return (
    <li style={{ height: rowHeight }}>
      <button
        type="button"
        className="graph-go"
        title={transition.condition}
        aria-label={words.filter((word) => word !== undefined).join(', ')}
        disabled={target === undefined}
        onClick={() => onOpen(transition.to)}
        onFocus={onFocus}
      >
        <Icon name={triggerIcons[transition.by]} size={13} />
        <span className="graph-label">{label}</span>
        {outcome !== undefined && <span className="graph-outcome">{outcome}</span>}
        {opening !== undefined && <Icon name={opening} size={13} />}
      </button>
      <GapButton count={findings.length} what={label} onClick={() => onReason(transition.id)} />
    </li>
  );
}

function GapButton({
  count,
  what,
  onClick,
}: {
  readonly count: number;
  readonly what: string;
  readonly onClick: () => void;
}) {
  if (count === 0) return null;
  return (
    <button
      type="button"
      className="graph-gap"
      aria-label={`${what}에서 확인할 곳 ${count}개의 이유`}
      onClick={onClick}
    >
      <Icon name="warning" size={14} />
      {count}
    </button>
  );
}
