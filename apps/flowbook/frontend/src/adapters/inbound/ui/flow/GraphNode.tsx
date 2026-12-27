import type { Flow, NodeKind, Opening, Trigger } from '../../../../domain/flow/flow';
import type { PlacedCard } from '../../../../domain/flow/layout';
import { headHeight, rowHeight, triggerOf } from '../../../../domain/flow/layout';
import type { Link } from '../../../../domain/flow/picture';
import { findingsOn } from '../../../../domain/flow/picture';
import {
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

/** 그래프에서 누른 표시나 선. 카드의 빈틈, 합친 이동, 가려진 이동 가운데 하나다. */
export interface Detail {
  readonly card: string;
  readonly what: 'findings' | 'moves' | 'hidden';
  /** 이동 하나만 볼 때 그 이동이 가는 카드. */
  readonly to?: string;
}

/** 배율에 따라 카드에 적는 양. 이동까지 모두, 이름만, 종류의 모양만. */
export type CardSize = 'full' | 'name' | 'shape';

export interface GraphNodeProps {
  readonly placed: PlacedCard;
  readonly flow: Flow;
  readonly size: CardSize;
  readonly scale: number;
  readonly selected: boolean;
  /** 접혀 있는 상태의 것까지 합친 지적과 댓글. */
  readonly findings: readonly NotedFinding[];
  readonly comments: number;
  readonly onOpen: (node: string) => void;
  readonly onDetail: (what: Detail['what'], to?: string) => void;
  /** 상태를 펼치거나 접는다. */
  readonly onStates: () => void;
  readonly onFocus: () => void;
  readonly onHint: (shown: boolean) => void;
}

export function GraphNode(props: GraphNodeProps) {
  const {
    placed: {
      card: { node },
      x,
      y,
      width,
      height,
    },
    size,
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
      {size === 'full' ? <FullNode {...props} /> : <SimpleNode {...props} />}
    </div>
  );
}

/** 화면에서 이만한 크기로 보이게 글자를 키운다. */
const nameSize = 12;
const nameLeading = 15;

function SimpleNode({
  placed: {
    card: { node, states },
    height,
  },
  size,
  scale,
  selected,
  findings,
  comments,
  onOpen,
  onFocus,
  onHint,
}: GraphNodeProps) {
  const [worst] = findings;
  const counts = [
    worst === undefined ? undefined : `지적 ${findings.length}`,
    comments === 0 ? undefined : `댓글 ${comments}`,
    states === 0 ? undefined : `상태 ${states}`,
  ].filter((word) => word !== undefined);
  const lines = Math.max(1, Math.floor((height * scale) / nameLeading));
  // 셋이 다 있으면 한 줄에 들어가지 않는다.
  const countLines = lines > 1 ? Math.min(lines - 1, Math.ceil(counts.length / 2)) : 0;
  return (
    <button
      type="button"
      className="graph-simple"
      data-finding={worst?.kind}
      aria-current={selected ? 'true' : undefined}
      aria-label={[kindName(node), node.name, ...counts].join(', ')}
      onClick={() => onOpen(node.id)}
      onFocus={() => {
        onFocus();
        onHint(true);
      }}
      onBlur={() => onHint(false)}
      onPointerEnter={() => onHint(true)}
      onPointerLeave={() => onHint(false)}
    >
      {size === 'name' ? (
        <span style={{ fontSize: nameSize / scale, lineHeight: `${nameLeading / scale}px` }}>
          <strong style={{ WebkitLineClamp: lines - countLines }}>{node.name}</strong>
          {countLines > 0 && <small>{counts.join(' · ')}</small>}
        </span>
      ) : (
        <Icon
          name={worst === undefined ? kindIcons[node.kind] : findingIcons[worst.kind]}
          size={Math.min(height * 0.7, 150)}
        />
      )}
    </button>
  );
}

function FullNode({
  placed: { card },
  flow,
  selected,
  findings,
  comments,
  onOpen,
  onDetail,
  onStates,
  onFocus,
}: GraphNodeProps) {
  const { node, links, hidden, states, expanded, order } = card;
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
            {order !== undefined && <span className="graph-order">{order}</span>}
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
        <ReasonButton findings={findings} what={node.name} onClick={() => onDetail('findings')} />
      </div>
      {(states > 0 || links.length > 0 || hidden.length > 0) && (
        <ul>
          {states > 0 && (
            <li style={{ height: rowHeight }}>
              <button
                type="button"
                className="graph-states"
                aria-expanded={expanded}
                aria-label={`${node.name}의 상태 ${states}개 ${expanded ? '접기' : '펼치기'}`}
                onClick={onStates}
                onFocus={onFocus}
              >
                <Icon name="state" size={13} />
                상태 {states}
                <span>{expanded ? '접기' : '펼치기'}</span>
                <Icon name={expanded ? 'fold' : 'open'} size={13} />
              </button>
            </li>
          )}
          {links.map((link) => (
            <LinkRow
              key={link.to}
              link={link}
              flow={flow}
              findings={findingsOn(link, findings)}
              onOpen={onOpen}
              onDetail={onDetail}
              onFocus={onFocus}
            />
          ))}
          {hidden.length > 0 && (
            <li style={{ height: rowHeight }}>
              <button
                type="button"
                className="graph-hidden"
                aria-label={`${node.name}에서 나가는 가려진 이동 ${hidden.length}개 보기`}
                onClick={() => onDetail('hidden')}
                onFocus={onFocus}
              >
                가려진 이동 {hidden.length}
              </button>
            </li>
          )}
        </ul>
      )}
    </>
  );
}

/** 두 카드를 잇는 이동. 여럿이면 첫 이름과 나머지의 수를 적고, 누르면 이름을 모두 펼친다. */
function LinkRow({
  link,
  flow,
  findings,
  onOpen,
  onDetail,
  onFocus,
}: Pick<GraphNodeProps, 'flow' | 'findings' | 'onOpen' | 'onDetail' | 'onFocus'> & {
  readonly link: Link;
}) {
  const [first] = link.moves;
  if (first === undefined) return null;
  const { transition } = first;
  const merged = link.moves.length > 1;
  const opening = merged ? undefined : openingIcons[transition.open];
  const outcome = merged || transition.on === 'NEXT' ? undefined : outcomes[transition.on];
  const label = transitionLabel(transition);
  const target = link.lost ? `도착할 노드가 없음: ${link.to}` : `도착: ${nodeName(flow, link.to)}`;
  const words = merged
    ? [`이동 ${link.moves.length}개`, label, '이름 모두 보기', target]
    : [
        triggers[transition.by],
        outcome,
        label,
        transition.open === 'PAGE' ? undefined : openings[transition.open],
        target,
      ];
  const names = link.moves.map((move) => transitionLabel(move.transition));
  const pressed = () => {
    if (merged) onDetail('moves', link.to);
    // 갈 곳이 없으면 왜 없는지 보여 준다. 흐리게 막아 두면 봐야 할 빈틈이 가장 안 보인다.
    else if (link.lost) onDetail('findings', link.to);
    else onOpen(transition.to);
  };
  return (
    <li style={{ height: rowHeight }}>
      <button
        type="button"
        className="graph-go"
        data-lost={link.lost ? '' : undefined}
        title={(merged ? names : [label, transition.condition])
          .filter((word) => word !== undefined)
          .join('\n')}
        aria-label={words.filter((word) => word !== undefined).join(', ')}
        onClick={pressed}
        onFocus={onFocus}
      >
        <Icon name={triggerIcons[triggerOf(link)]} size={13} />
        <span className="graph-label">{label}</span>
        {merged && <span className="graph-more">외 {link.moves.length - 1}</span>}
        {outcome !== undefined && <span className="graph-outcome">{outcome}</span>}
        {opening !== undefined && <Icon name={opening} size={13} />}
      </button>
      <ReasonButton findings={findings} what={label} onClick={() => onDetail('findings', link.to)} />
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
