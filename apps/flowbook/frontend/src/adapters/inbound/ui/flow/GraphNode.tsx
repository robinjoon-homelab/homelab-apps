import type { Flow, NodeKind, Opening, Transition, Trigger } from '../../../../domain/flow/flow';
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
import type { NotedFinding } from '../../../../domain/flow/review';
import type { IconName } from '../common/Icon';
import { Icon } from '../common/Icon';
import { countByKind, findingIcons } from './FindingBadge';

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

export interface GraphNodeProps {
  readonly placed: PlacedNode;
  readonly flow: Flow;
  /** 이름을 읽을 수 없는 배율이다. 종류의 모양만 그린다. */
  readonly simple: boolean;
  readonly selected: boolean;
  readonly findings: readonly NotedFinding[];
  readonly comments: number;
  readonly onOpen: (node: string) => void;
  readonly onReason: (inner?: string) => void;
  readonly onFocus: () => void;
  readonly onHint: (shown: boolean) => void;
}

export function GraphNode(props: GraphNodeProps) {
  const {
    placed: { node, x, y, width, height },
    simple,
    selected,
  } = props;
  return (
    <div
      className="graph-node"
      data-node={node.id}
      data-kind={node.kind}
      data-selected={selected ? '' : undefined}
      style={{ left: x, top: y, width, height }}
    >
      {simple ? <SimpleNode {...props} /> : <FullNode {...props} />}
    </div>
  );
}

function SimpleNode({
  placed: { node, height },
  selected,
  findings,
  onOpen,
  onFocus,
  onHint,
}: GraphNodeProps) {
  const [worst] = findings;
  return (
    <button
      type="button"
      className="graph-simple"
      data-finding={worst?.kind}
      aria-current={selected ? 'true' : undefined}
      aria-label={`${kindName(node)}, ${node.name}${worst === undefined ? '' : `, 지적 ${findings.length}`}`}
      onClick={() => onOpen(node.id)}
      onFocus={() => {
        onFocus();
        onHint(true);
      }}
      onBlur={() => onHint(false)}
      onPointerEnter={() => onHint(true)}
      onPointerLeave={() => onHint(false)}
    >
      <Icon
        name={worst === undefined ? kindIcons[node.kind] : findingIcons[worst.kind]}
        size={height * 0.7}
      />
    </button>
  );
}

function FullNode({
  placed: { node },
  flow,
  selected,
  findings,
  comments,
  onOpen,
  onReason,
  onFocus,
}: GraphNodeProps) {
  return (
    <>
      <div className="graph-head" style={{ height: headHeight }}>
        <button
          type="button"
          className="graph-name"
          title={node.name}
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
        <ReasonButton findings={findings} what={node.name} onClick={() => onReason()} />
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
    </>
  );
}

function TransitionRow({
  transition,
  flow,
  findings,
  onOpen,
  onReason,
  onFocus,
}: Pick<GraphNodeProps, 'flow' | 'findings' | 'onOpen' | 'onReason' | 'onFocus'> & {
  readonly transition: Transition;
}) {
  const missing = nodeOf(flow, transition.to) === undefined;
  const opening = openingIcons[transition.open];
  const outcome = transition.on === 'NEXT' ? undefined : outcomes[transition.on];
  const label = transitionLabel(transition);
  const words = [
    triggers[transition.by],
    outcome,
    label,
    transition.open === 'PAGE' ? undefined : openings[transition.open],
    missing ? `도착할 노드가 없음: ${transition.to}` : `도착: ${nodeName(flow, transition.to)}`,
  ];
  return (
    <li style={{ height: rowHeight }}>
      <button
        type="button"
        className="graph-go"
        data-lost={missing ? '' : undefined}
        title={[label, transition.condition].filter((word) => word !== undefined).join('\n')}
        aria-label={words.filter((word) => word !== undefined).join(', ')}
        // 갈 곳이 없으면 왜 없는지 보여 준다. 흐리게 막아 두면 봐야 할 빈틈이 가장 안 보인다.
        onClick={() => (missing ? onReason(transition.id) : onOpen(transition.to))}
        onFocus={onFocus}
      >
        <Icon name={triggerIcons[transition.by]} size={13} />
        <span className="graph-label">{label}</span>
        {outcome !== undefined && <span className="graph-outcome">{outcome}</span>}
        {opening !== undefined && <Icon name={opening} size={13} />}
      </button>
      <ReasonButton findings={findings} what={label} onClick={() => onReason(transition.id)} />
    </li>
  );
}

function ReasonButton({
  findings,
  what,
  onClick,
}: {
  readonly findings: readonly NotedFinding[];
  readonly what: string;
  readonly onClick: () => void;
}) {
  const [worst] = findings;
  if (worst === undefined) return null;
  return (
    <button
      type="button"
      className="graph-gap"
      data-finding={worst.kind}
      title={countByKind(findings)}
      aria-label={`${what}의 지적 ${findings.length}개 이유 보기: ${countByKind(findings)}`}
      onClick={onClick}
    >
      <Icon name={findingIcons[worst.kind]} size={14} />
      {findings.length}
    </button>
  );
}
