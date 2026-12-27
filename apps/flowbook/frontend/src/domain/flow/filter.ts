import type { Flow } from './flow';
import { nodeOf } from './flow';
import type { Step } from './route';
import { shortestRoute } from './route';

/** 그래프에서 무엇을 볼지. 흐름은 그대로 두고 보는 모양만 바꾼다. */
export interface Filter {
  /** 상태를 펼친 화면. 처음에는 모두 접혀 있다. */
  readonly expanded: 'all' | readonly string[];
  /** 고른 화면 주변만 본다. */
  readonly near?: Near;
  /** 사람이 누르는 이동만 본다. */
  readonly onlyPressed: boolean;
  /** 두 자리를 잇는 길 하나만 본다. 길이 있으면 나머지 고른 것보다 앞선다. */
  readonly route?: RouteEnds;
}

export type Direction = 'out' | 'in' | 'both';
export type Reach = 1 | 2 | 3 | 'all';

export interface Near {
  readonly direction: Direction;
  readonly reach: Reach;
}

export interface RouteEnds {
  readonly from: string;
  readonly to: string;
}

export const firstLook: Filter = { expanded: [], onlyPressed: false };
export const everything: Filter = { expanded: 'all', onlyPressed: false };
export const firstNear: Near = { direction: 'out', reach: 1 };

/** 고른 두 자리를 잇는 길. 길을 찾는 중이 아니거나 길이 없으면 undefined다. */
export function routeOf(flow: Flow, { route, onlyPressed }: Filter): readonly Step[] | undefined {
  return route === undefined ? undefined : shortestRoute(flow, route.from, route.to, onlyPressed);
}

/** 길이 지나는 노드. 출발이 맨 앞이다. */
export function stopsOf({ from }: RouteEnds, route: readonly Step[]): readonly string[] {
  return [from, ...route.map((step) => step.to.id)];
}

/**
 * [selected]가 보이도록 맞춘 필터. 고른 노드는 다른 필터에서는 늘 보이고, 길을 볼 때만 길 밖에 있을 수 있다. 그때는
 * 길을 거둔다. 흐름에서 없어진 노드를 잇는 길도 거둔다.
 */
export function showingNode(flow: Flow, filter: Filter, selected: string): Filter {
  const ends = filter.route;
  if (ends === undefined) return filter;
  const known = nodeOf(flow, ends.from) !== undefined && nodeOf(flow, ends.to) !== undefined;
  const route = routeOf(flow, filter);
  const kept = known && (route === undefined || stopsOf(ends, route).includes(selected));
  return kept ? filter : { ...filter, route: undefined };
}

/** 화면 하나의 상태를 펼치거나 접는다. */
export function withStates(flow: Flow, filter: Filter, screen: string, open: boolean): Filter {
  const before =
    filter.expanded === 'all'
      ? flow.nodes.filter((node) => node.kind === 'SCREEN').map((node) => node.id)
      : filter.expanded;
  const others = before.filter((id) => id !== screen);
  return { ...filter, expanded: open ? [...others, screen] : others };
}
