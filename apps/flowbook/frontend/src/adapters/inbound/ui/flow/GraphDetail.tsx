import type { Flow } from '../../../../domain/flow/flow';
import { nodeOf } from '../../../../domain/flow/flow';
import type { Card, Move } from '../../../../domain/flow/picture';
import { findingsOn } from '../../../../domain/flow/picture';
import type { NotedFinding } from '../../../../domain/flow/review';
import {
  describePlace,
  explain,
  nodeName,
  openings,
  outcomes,
  transitionLabel,
  triggers,
} from '../../../../domain/flow/words';
import { Icon } from '../common/Icon';
import { FindingBadge } from './FindingBadge';
import type { Detail } from './GraphNode';
import { triggerIcons } from './GraphNode';

/** 누른 것의 내용. 그래프를 가리지 않게 아래에 붙인다. */
export function GraphDetail({
  flow,
  detail,
  card,
  findingsOf,
  onOpen,
  onClose,
}: {
  readonly flow: Flow;
  readonly detail: Detail;
  /** 걸러져 사라졌으면 없다. */
  readonly card: Card | undefined;
  readonly findingsOf: (card: Card) => readonly NotedFinding[];
  readonly onOpen: (node: string) => void;
  readonly onClose: () => void;
}) {
  if (card === undefined) return null;
  const link = card.links.find((candidate) => candidate.to === detail.to);
  const close = (
    <button type="button" className="plain square" aria-label="닫기" onClick={onClose}>
      <Icon name="close" />
    </button>
  );
  if (detail.what === 'findings') {
    const all = findingsOf(card);
    const findings = link === undefined ? all : findingsOn(link, all);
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
        {close}
      </div>
    );
  }
  const moves = detail.what === 'hidden' ? card.hidden : (link?.moves ?? []);
  if (moves.length === 0) return null;
  const title =
    detail.what === 'hidden'
      ? `${card.node.name}에서 나가는 가려진 이동 ${moves.length}개`
      : `${card.node.name} → ${nodeName(flow, detail.to ?? '')}: 이동 ${moves.length}개`;
  return (
    <div className="graph-moves" role="status">
      <div>
        <h3>{title}</h3>
        <ul>
          {moves.map((move) => (
            <MoveItem
              key={`${move.from.id}/${move.transition.id}`}
              flow={flow}
              move={move}
              card={card}
              onOpen={onOpen}
            />
          ))}
        </ul>
      </div>
      {close}
    </div>
  );
}

function MoveItem({
  flow,
  move: { from, transition },
  card,
  onOpen,
}: {
  readonly flow: Flow;
  readonly move: Move;
  readonly card: Card;
  readonly onOpen: (node: string) => void;
}) {
  const lost = nodeOf(flow, transition.to) === undefined;
  const label = transitionLabel(transition);
  const words = [
    from.id === card.node.id ? undefined : `${from.name}에서`,
    triggers[transition.by],
    transition.on === 'NEXT' ? undefined : outcomes[transition.on],
    transition.open === 'PAGE' ? undefined : openings[transition.open],
    transition.condition,
  ];
  return (
    <li>
      <Icon name={triggerIcons[transition.by]} size={14} />
      <span>
        <strong>{label}</strong> →{' '}
        {lost ? (
          <span className="lost">도착할 노드가 없음: {transition.to}</span>
        ) : (
          <button type="button" className="link" onClick={() => onOpen(transition.to)}>
            {nodeName(flow, transition.to)}
          </button>
        )}
        <span className="quiet"> {words.filter((word) => word !== undefined).join(' · ')}</span>
      </span>
    </li>
  );
}
