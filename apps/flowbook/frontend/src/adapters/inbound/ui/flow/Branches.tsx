import type { Flow, FlowNode, Transition } from '../../../../domain/flow/flow';
import { nodeOf } from '../../../../domain/flow/flow';
import { nodeName, openings, outcomes, transitionLabel, triggers } from '../../../../domain/flow/words';
import { Icon } from '../common/Icon';
import { openingIcons, triggerIcons } from './GraphNode';

const questions = {
  START: '시작한 뒤',
  DECISION: '어느 쪽인가요?',
  PROCESS: '어떻게 끝났나요?',
  EXTERNAL: '어떻게 돌아오나요?',
} as const;

/** 화면이 없는 노드에서 갈래를 고른다. */
export function Branches({
  flow,
  node,
  onGo,
}: {
  readonly flow: Flow;
  readonly node: FlowNode;
  readonly onGo: (transition: Transition) => void;
}) {
  if (node.go.length === 0) {
    return (
      <p className="branches quiet" role="status">
        {node.kind === 'END' ? '흐름이 여기서 끝납니다.' : '여기서 나가는 이동이 없습니다.'}
      </p>
    );
  }
  const question = questions[node.kind as keyof typeof questions];
  return (
    <div className="branches" role="group" aria-label={`${node.name}의 갈래`}>
      <h3>{question}</h3>
      <BranchList flow={flow} transitions={node.go} onGo={onGo} />
    </div>
  );
}

export function BranchList({
  flow,
  transitions,
  onGo,
}: {
  readonly flow: Flow;
  readonly transitions: readonly Transition[];
  readonly onGo: (transition: Transition) => void;
}) {
  return (
    <ul>
      {transitions.map((transition) => {
        const opening = openingIcons[transition.open];
        const missing = nodeOf(flow, transition.to) === undefined;
        return (
          <li key={transition.id}>
            <button
              type="button"
              disabled={missing}
              data-lost={missing ? '' : undefined}
              onClick={() => onGo(transition)}
            >
              <Icon name={triggerIcons[transition.by]} />
              <span className="branch-words">
                <strong>
                  {transition.on !== 'NEXT' && (
                    <span className="graph-outcome">{outcomes[transition.on]}</span>
                  )}
                  {transitionLabel(transition)}
                </strong>
                <small>
                  {triggers[transition.by]} · {missing ? '도착할 노드가 없음' : nodeName(flow, transition.to)}
                  {transition.open !== 'PAGE' && ` · ${openings[transition.open]}`}
                  {transition.condition !== undefined && ` · ${transition.condition}`}
                </small>
              </span>
              <Icon name={opening ?? 'forward'} />
            </button>
          </li>
        );
      })}
    </ul>
  );
}
