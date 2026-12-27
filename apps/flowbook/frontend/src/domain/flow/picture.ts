import type { Filter, Near } from './filter';
import { routeOf, stopsOf } from './filter';
import type { Finding, Flow, FlowNode, Transition } from './flow';
import type { Step } from './route';
import { movesFrom } from './route';

/** 이동 하나와 그 이동이 나가는 노드. */
export interface Move {
  readonly from: FlowNode;
  readonly transition: Transition;
}

/** 두 카드를 잇는 선. 같은 두 카드 사이의 이동을 하나로 합친다. */
export interface Link {
  /** 도착 카드. 도착할 노드가 흐름에 없으면 그 ID다. */
  readonly to: string;
  readonly lost: boolean;
  readonly moves: readonly Move[];
}

export interface Card {
  readonly node: FlowNode;
  /** 함께 놓을 묶음. 화면과 펼친 상태가 한 묶음이고, 화면의 ID가 이름이다. */
  readonly group: string;
  readonly links: readonly Link[];
  /** 이 카드에 접혀 있는 상태. 빈틈과 댓글을 이 카드에 합쳐서 알린다. */
  readonly folded: readonly FlowNode[];
  /** 이 화면이 가진 상태의 수. 접고 펼 것이 없는 카드는 0이다. */
  readonly states: number;
  readonly expanded: boolean;
  /** 필터에 가려진 이동. 접힌 상태끼리 오가는 이동은 넣지 않는다. */
  readonly hidden: readonly Move[];
  /** 길에서 몇 번째인지. 길을 보고 있을 때만 있다. */
  readonly order?: number;
}

/** 필터를 거쳐 그래프에 그릴 것. */
export interface Picture {
  readonly cards: readonly Card[];
  /** 묶음을 놓을 열. 주변을 보면 고른 화면에서 떨어진 단계이고, 길을 보면 위에서 아래로 읽어 가는 열이다. */
  readonly ranks: ReadonlyMap<string, number> | undefined;
  /** 흐름이 가진 노드의 수. */
  readonly total: number;
  /** 길을 보고 있으면 그 길이다. */
  readonly route: readonly Step[] | undefined;
}

export function pictureOf(flow: Flow, filter: Filter, selected: string): Picture {
  const route = routeOf(flow, filter);
  if (filter.route !== undefined && route !== undefined) {
    if (stopsOf(filter.route, route).includes(selected)) return routePicture(flow, filter.route.from, route);
  }
  const { groups, groupOf } = groupsOf(flow);
  const seen = (transition: Transition) => !filter.onlyPressed || transition.by === 'USER';
  const home = groupOf.get(selected);
  const near = filter.near && home !== undefined ? nearby(flow, groupOf, home, filter.near, seen) : undefined;
  const joined = filter.onlyPressed ? joinedBy(flow, seen) : undefined;
  const stays = (node: FlowNode) =>
    joined === undefined || joined.has(node.id) || node.kind === 'START' || node.id === selected;

  const cardOf = new Map<string, string>();
  const shown: Pick<Card, 'node' | 'group' | 'folded' | 'states' | 'expanded'>[] = [];
  for (const { head, states } of groups) {
    const visible = head.id === home || ((near?.ranks.has(head.id) ?? true) && [head, ...states].some(stays));
    if (!visible) continue;
    const open = filter.expanded === 'all' || filter.expanded.includes(head.id);
    const unfolded = states.filter((state) => state.id === selected || (open && stays(state)));
    const folded = states.filter((state) => !unfolded.includes(state));
    for (const node of [head, ...folded]) cardOf.set(node.id, head.id);
    shown.push({ node: head, group: head.id, folded, states: states.length, expanded: open });
    for (const state of unfolded) {
      cardOf.set(state.id, state.id);
      shown.push({ node: state, group: head.id, folded: [], states: 0, expanded: false });
    }
  }
  const cards = shown.map((card): Card => {
    const { node, group, folded } = card;
    const links = new Map<string, { readonly lost: boolean; readonly moves: Move[] }>();
    const hidden: Move[] = [];
    for (const from of [node, ...folded]) {
      for (const transition of from.go) {
        const target = groupOf.get(transition.to);
        const to = cardOf.get(transition.to);
        if (to === node.id && folded.length > 0) continue;
        const lost = target === undefined;
        const drawn = lost || (to !== undefined && (near?.joins(group, target) ?? true));
        if (!seen(transition) || !drawn) {
          hidden.push({ from, transition });
          continue;
        }
        const key = to ?? transition.to;
        const link = links.get(key) ?? { lost, moves: [] };
        link.moves.push({ from, transition });
        links.set(key, link);
      }
    }
    return { ...card, hidden, links: [...links].map(([to, link]) => ({ to, ...link })) };
  });
  return {
    cards,
    ranks: near?.ranks,
    total: flow.nodes.length,
    route: undefined,
  };
}

/** 이 선에 합친 이동에 달린 지적. */
export function findingsOn<T extends Finding>(link: Link, findings: readonly T[]): readonly T[] {
  return findings.filter(({ at }) =>
    link.moves.some((move) => move.from.id === at[0] && move.transition.id === at[1]),
  );
}

interface Group {
  readonly head: FlowNode;
  readonly states: readonly FlowNode[];
}

/** 화면과 그 상태를 묶는다. 주인 화면이 없는 상태는 혼자 남는다. */
function groupsOf(flow: Flow): {
  readonly groups: readonly Group[];
  readonly groupOf: ReadonlyMap<string, string>;
} {
  const screens = new Set(flow.nodes.filter((node) => node.kind === 'SCREEN').map((node) => node.id));
  const groupOf = new Map<string, string>();
  const states = new Map<string, FlowNode[]>();
  const heads: FlowNode[] = [];
  for (const node of flow.nodes) {
    const owner = node.kind === 'STATE' && screens.has(node.screen ?? '') ? (node.screen ?? '') : node.id;
    groupOf.set(node.id, owner);
    if (owner === node.id) heads.push(node);
    else states.set(owner, [...(states.get(owner) ?? []), node]);
  }
  return { groups: heads.map((head) => ({ head, states: states.get(head.id) ?? [] })), groupOf };
}

/** 다른 노드와 이어진 노드. 자기에게 돌아오는 이동은 잇는 것으로 치지 않는다. */
function joinedBy(flow: Flow, seen: (transition: Transition) => boolean): ReadonlySet<string> {
  const known = new Set(flow.nodes.map((node) => node.id));
  const joined = new Set<string>();
  for (const node of flow.nodes) {
    for (const transition of node.go.filter(seen)) {
      if (transition.to === node.id) continue;
      joined.add(node.id);
      if (known.has(transition.to)) joined.add(transition.to);
    }
  }
  return joined;
}

interface Nearby {
  /** 고른 화면에서 떨어진 단계. 나가는 쪽은 양수, 들어오는 쪽은 음수다. 양쪽에서 닿으면 가까운 쪽을 따른다. */
  readonly ranks: ReadonlyMap<string, number>;
  /** 두 묶음 사이의 이동이 고른 화면에서 이어 온 것인지. */
  readonly joins: (from: string, to: string) => boolean;
}

/** 묶음을 하나로 세어 [home]에서 고른 단계 안에 닿는 것. 펼치고 접어도 단계가 바뀌지 않는다. */
function nearby(
  flow: Flow,
  groupOf: ReadonlyMap<string, string>,
  home: string,
  { direction, reach }: Near,
  seen: (transition: Transition) => boolean,
): Nearby {
  const next = new Map<string, Set<string>>();
  const previous = new Map<string, Set<string>>();
  const connect = (side: Map<string, Set<string>>, from: string, to: string) =>
    side.set(from, (side.get(from) ?? new Set<string>()).add(to));
  for (const node of flow.nodes) {
    const from = groupOf.get(node.id) ?? node.id;
    for (const transition of node.go.filter(seen)) {
      const to = groupOf.get(transition.to);
      if (to === undefined || to === from) continue;
      connect(next, from, to);
      connect(previous, to, from);
    }
  }
  const limit = reach === 'all' ? Number.POSITIVE_INFINITY : reach;
  const after = direction === 'in' ? new Map<string, number>() : depthsFrom(home, next, limit);
  const before = direction === 'out' ? new Map<string, number>() : depthsFrom(home, previous, limit);
  const inside = (depths: ReadonlyMap<string, number>, group: string) => (depths.get(group) ?? limit) < limit;
  const ranks = new Map(after);
  for (const [group, depth] of before) {
    if (depth < (after.get(group) ?? Number.POSITIVE_INFINITY)) ranks.set(group, -depth);
  }
  return {
    ranks: ranks.set(home, 0),
    joins: (from, to) => from === to || inside(after, from) || inside(before, to),
  };
}

function depthsFrom(
  home: string,
  links: ReadonlyMap<string, ReadonlySet<string>>,
  limit: number,
): ReadonlyMap<string, number> {
  const depths = new Map([[home, 0]]);
  const waiting = [home];
  for (let group = waiting.shift(); group !== undefined; group = waiting.shift()) {
    const depth = depths.get(group) ?? 0;
    if (depth >= limit) continue;
    for (const other of links.get(group) ?? []) {
      if (depths.has(other)) continue;
      depths.set(other, depth + 1);
      waiting.push(other);
    }
  }
  return depths;
}

/** 길에 있는 노드를 지나는 순서대로 하나씩 놓는다. 상태도 따로 보인다. */
function routePicture(flow: Flow, from: string, route: readonly Step[]): Picture {
  const byId = new Map(flow.nodes.map((node) => [node.id, node]));
  const stops = stopsOf({ from, to: '' }, route).flatMap((id) => byId.get(id) ?? []);
  // 옆으로만 늘어놓으면 길이 조금만 길어도 글자를 읽을 수 없게 작아진다. 정사각형에 가깝게 접는다.
  const rows = stops.length <= 3 ? 1 : Math.ceil(Math.sqrt(stops.length));
  return {
    cards: stops.map((node, index) => {
      const step = route[index];
      return {
        node,
        order: index + 1,
        group: node.id,
        folded: [],
        states: 0,
        expanded: false,
        links:
          step === undefined
            ? []
            : [{ to: step.to.id, lost: false, moves: [{ from: node, transition: step.transition }] }],
        hidden: movesFrom(flow, node)
          .filter((transition) => transition !== step?.transition)
          .map((transition) => ({ from: node, transition })),
      };
    }),
    ranks: new Map(stops.map((node, index) => [node.id, Math.floor(index / rows)])),
    total: flow.nodes.length,
    route,
  };
}
