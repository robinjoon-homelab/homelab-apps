import { transitionsOf } from './describe';
import type { Flow, FlowNode, Transition } from './flow';
import { nodeOf, shownElements } from './flow';

/** 길의 한 걸음. [from]에서 [transition]을 일으키면 [to]에 닿는다. */
export interface Step {
  readonly from: FlowNode;
  readonly transition: Transition;
  readonly to: FlowNode;
}

/**
 * 이 자리에서 실제로 할 수 있는 이동. 상태에서는 주인 화면의 이동도 쓸 수 있지만, 그 이동을 일으키는 요소가 상태에도
 * 보이고 눌릴 때만이다. 시안에서 누를 수 있는 것과 같은 규칙이다.
 */
export function movesFrom(flow: Flow, node: FlowNode): readonly Transition[] {
  const body = flow.bodies.get(node.id);
  const pressed =
    body === undefined ? [] : shownElements(body).flatMap((element) => transitionsOf(flow, node, element));
  return [...new Set([...node.go, ...pressed])];
}

/** 이동 수가 가장 적은 길. 같으면 먼저 적힌 이동을 따른다. 길이 없으면 undefined이고, 출발이 곧 도착이면 비어 있다. */
export function shortestRoute(
  flow: Flow,
  from: string,
  to: string,
  onlyPressed: boolean,
): readonly Step[] | undefined {
  const start = nodeOf(flow, from);
  if (start === undefined || nodeOf(flow, to) === undefined) return undefined;
  const nodes = new Map(flow.nodes.map((node) => [node.id, node]));
  const reachedBy = new Map<string, Step>();
  const waiting = [start];
  for (let node = waiting.shift(); node !== undefined && node.id !== to; node = waiting.shift()) {
    for (const transition of movesFrom(flow, node)) {
      const next = nodes.get(transition.to);
      if (next === undefined || next === start || reachedBy.has(next.id)) continue;
      if (onlyPressed && transition.by !== 'USER') continue;
      reachedBy.set(next.id, { from: node, transition, to: next });
      waiting.push(next);
    }
  }
  if (from !== to && !reachedBy.has(to)) return undefined;
  const steps: Step[] = [];
  for (let step = reachedBy.get(to); step !== undefined; step = reachedBy.get(step.from.id)) steps.push(step);
  return steps.toReversed();
}
