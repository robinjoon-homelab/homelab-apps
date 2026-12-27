import { useMemo, useState } from 'react';
import type { Filter } from '../../../../domain/flow/filter';
import type { Flow, FlowNode, Transition } from '../../../../domain/flow/flow';
import { nodeOf } from '../../../../domain/flow/flow';
import type { Step } from '../../../../domain/flow/route';
import { shortestRoute } from '../../../../domain/flow/route';
import { outcomes, transitionLabel, triggers } from '../../../../domain/flow/words';
import { Icon } from '../common/Icon';
import { triggerIcons } from './GraphNode';
import { NodePicker } from './NodePicker';

/** 두 자리를 잇는 가장 짧은 길을 찾고, 무엇을 눌러야 하는지 차례대로 적는다. */
export function RouteFinder({
  flow,
  route,
  filter,
  selected,
  onFilter,
  onFind,
}: {
  readonly flow: Flow;
  readonly route: readonly Step[] | undefined;
  readonly filter: Filter;
  readonly selected: string;
  readonly onFilter: (filter: Filter) => void;
  readonly onFind: (node: string) => void;
}) {
  /** 도착을 고르기 전에 미리 고른 출발. 고르지 않으면 지금 보는 자리다. */
  const [chosen, setChosen] = useState<string>();
  const from = filter.route?.from ?? chosen ?? selected;
  const to = filter.route?.to;
  const walk = (ends: { readonly from: string; readonly to: string }) => onFilter({ ...filter, route: ends });
  return (
    <div className="route-finder" role="group" aria-label="길 찾기">
      <div className="route-ends">
        <span>
          출발
          <NodePicker
            flow={flow}
            label="출발"
            value={nodeOf(flow, from)}
            onPick={(node) => (to === undefined ? setChosen(node.id) : walk({ from: node.id, to }))}
          />
        </span>
        <span>
          도착
          <NodePicker
            flow={flow}
            label="도착"
            value={nodeOf(flow, to)}
            onPick={(node) => walk({ from, to: node.id })}
          />
        </span>
      </div>
      {to === undefined ? (
        <p className="quiet">도착을 고르면 가장 짧은 길을 보여 줍니다.</p>
      ) : route === undefined ? (
        <NoRoute flow={flow} from={from} to={to} filter={filter} onFilter={onFilter} />
      ) : (
        <Steps route={route} end={nodeOf(flow, to)} selected={selected} onFind={onFind} />
      )}
    </div>
  );
}

function NoRoute({
  flow,
  from,
  to,
  filter,
  onFilter,
}: {
  readonly flow: Flow;
  readonly from: string;
  readonly to: string;
  readonly filter: Filter;
  readonly onFilter: (filter: Filter) => void;
}) {
  const other = useMemo(
    () => filter.onlyPressed && shortestRoute(flow, from, to, false) !== undefined,
    [flow, from, to, filter.onlyPressed],
  );
  if (!other) return <p role="status">출발에서 도착까지 이어지는 길이 없습니다.</p>;
  return (
    <p role="status">
      사람이 누르는 이동만으로는 갈 수 없습니다. 시스템이 넘기는 이동까지 보면 길이 있습니다.{' '}
      <button type="button" className="link" onClick={() => onFilter({ ...filter, onlyPressed: false })}>
        모든 이동으로 찾기
      </button>
    </p>
  );
}

function Steps({
  route,
  end,
  selected,
  onFind,
}: {
  readonly route: readonly Step[];
  readonly end: FlowNode | undefined;
  readonly selected: string;
  readonly onFind: (node: string) => void;
}) {
  if (route.length === 0) return <p role="status">출발과 도착이 같습니다.</p>;
  const stop = (node: FlowNode) => (
    <button
      type="button"
      className="link"
      aria-current={node.id === selected ? 'step' : undefined}
      onClick={() => onFind(node.id)}
    >
      {node.name}
    </button>
  );
  return (
    <>
      <p role="status">가장 짧은 길: 이동 {route.length}번</p>
      <ol className="route-steps" aria-label="길의 순서">
        {route.map(({ from, transition }) => (
          <li key={from.id}>
            {stop(from)}
            <span>
              <Icon name={triggerIcons[transition.by]} size={13} /> {doing(transition)}
            </span>
          </li>
        ))}
        {end !== undefined && (
          <li>
            {stop(end)}
            <span>도착</span>
          </li>
        )}
      </ol>
    </>
  );
}

/** 이 자리에서 할 일. 사람이 누르지 않는 이동은 무엇이 넘기는지 적는다. */
function doing(transition: Transition): string {
  const label = transitionLabel(transition);
  const outcome = transition.on === 'NEXT' ? '' : ` (${outcomes[transition.on]})`;
  return transition.by === 'USER' ? `‘${label}’ 누르기` : `${triggers[transition.by]}: ${label}${outcome}`;
}
