import type { Flow, FlowNode, Transition } from './flow';

/*
 * 그래프를 왼쪽에서 오른쪽으로 놓는다. 화면과 그 상태들은 한 묶음으로 같은 열에 쌓는다.
 * 이동은 노드 안에 한 줄씩 적고 선은 그 줄에서 나간다. 선 위에 글자를 얹지 않아 겹쳐 읽을 일이 없다.
 */

export const nodeWidth = 232;
export const headHeight = 56;
export const rowHeight = 26;
const nodePadding = 8;
const stateGap = 14;
const groupPadding = 12;
const groupGap = 36;
const columnGap = 96;
const margin = 40;

export interface Box {
  readonly x: number;
  readonly y: number;
  readonly width: number;
  readonly height: number;
}

export interface PlacedNode extends Box {
  readonly node: FlowNode;
}

export interface PlacedEdge {
  readonly from: string;
  readonly to: string;
  readonly transition: Transition;
  readonly path: string;
}

export interface GraphLayout {
  readonly width: number;
  readonly height: number;
  readonly nodes: readonly PlacedNode[];
  readonly groups: readonly (Box & { readonly screen: string })[];
  readonly edges: readonly PlacedEdge[];
}

interface Group {
  readonly id: string;
  readonly members: readonly FlowNode[];
  readonly height: number;
}

export function nodeHeight(node: FlowNode): number {
  return headHeight + (node.go.length === 0 ? 0 : node.go.length * rowHeight + nodePadding);
}

export function layOut(flow: Flow): GraphLayout {
  const groups = groupsOf(flow);
  const groupOf = new Map(
    groups.flatMap((group) => group.members.map((node) => [node.id, group.id] as const)),
  );
  const links = groups.map((group) => ({
    id: group.id,
    next: [
      ...new Set(
        group.members
          .flatMap((node) => node.go.map((transition) => groupOf.get(transition.to)))
          .filter((id) => id !== undefined && id !== group.id),
      ),
    ] as string[],
  }));
  const columns = ordered(columnsOf(links, startsOf(flow, groupOf)), links);
  return place(groups, columns, flow);
}

function groupsOf(flow: Flow): readonly Group[] {
  const states = new Map<string | undefined, FlowNode[]>();
  for (const node of flow.nodes.filter(({ kind }) => kind === 'STATE')) {
    states.set(node.screen, [...(states.get(node.screen) ?? []), node]);
  }
  const screens = new Set(flow.nodes.filter((node) => node.kind === 'SCREEN').map((node) => node.id));
  return flow.nodes
    .filter((node) => node.kind !== 'STATE' || !screens.has(node.screen ?? ''))
    .map((node) => {
      const members = node.kind === 'SCREEN' ? [node, ...(states.get(node.id) ?? [])] : [node];
      const height = members.reduce(
        (sum, member) => sum + nodeHeight(member),
        (members.length - 1) * stateGap,
      );
      return { id: node.id, members, height: height + (members.length > 1 ? groupPadding * 2 : 0) };
    });
}

function startsOf(flow: Flow, groupOf: ReadonlyMap<string, string>): readonly string[] {
  const start = flow.nodes
    .filter((node) => node.kind === 'START')
    .map((node) => groupOf.get(node.id) ?? node.id);
  return start.length > 0 ? start : flow.nodes.slice(0, 1).map((node) => groupOf.get(node.id) ?? node.id);
}

interface Link {
  readonly id: string;
  readonly next: readonly string[];
}

/** 되돌아가는 이동을 뺀 가장 긴 길의 길이로 열을 정한다. 시작에서 갈 수 없는 묶음도 빠뜨리지 않는다. */
function columnsOf(links: readonly Link[], starts: readonly string[]): readonly (readonly string[])[] {
  const byId = new Map(links.map((link) => [link.id, link]));
  const order: string[] = [];
  const forward = new Map<string, string[]>(links.map((link) => [link.id, []]));
  const state = new Map<string, 'open' | 'done'>();
  for (const root of [...starts, ...links.map((link) => link.id)]) {
    if (state.has(root)) continue;
    state.set(root, 'open');
    const waiting = [{ id: root, index: 0 }];
    for (let top = waiting.at(-1); top !== undefined; top = waiting.at(-1)) {
      const next = byId.get(top.id)?.next[top.index];
      top.index += 1;
      if (next === undefined) {
        state.set(top.id, 'done');
        order.push(top.id);
        waiting.pop();
      } else if (state.get(next) !== 'open') {
        // 아직 열려 있는 묶음으로 가는 이동은 되돌아가는 길이다. 열을 정할 때 넣으면 끝나지 않는다.
        forward.get(top.id)?.push(next);
        if (!state.has(next)) {
          state.set(next, 'open');
          waiting.push({ id: next, index: 0 });
        }
      }
    }
  }
  const depth = new Map<string, number>();
  for (const id of order.toReversed()) {
    const own = depth.get(id) ?? 0;
    depth.set(id, own);
    for (const next of forward.get(id) ?? []) depth.set(next, Math.max(depth.get(next) ?? 0, own + 1));
  }
  const columns: string[][] = [];
  for (const link of links) (columns[depth.get(link.id) ?? 0] ??= []).push(link.id);
  return columns.filter((column) => column.length > 0);
}

/** 이웃한 열에 이어진 묶음의 평균 자리로 순서를 바꿔 선이 덜 엇갈리게 한다. */
function ordered(
  columns: readonly (readonly string[])[],
  links: readonly Link[],
): readonly (readonly string[])[] {
  const neighbours = new Map<string, Set<string>>(links.map((link) => [link.id, new Set(link.next)]));
  for (const link of links) for (const next of link.next) neighbours.get(next)?.add(link.id);
  let current = columns.map((column) => [...column]);
  for (let round = 0; round < 8; round += 1) {
    const forward = round % 2 === 0;
    const position = new Map(
      current.flatMap((column) => column.map((id, index) => [id, index / column.length])),
    );
    const indexes = current.map((_, index) => index);
    for (const index of forward ? indexes : indexes.toReversed()) {
      const side = new Set(current[forward ? index - 1 : index + 1] ?? []);
      const weight = (id: string) => {
        const near = [...(neighbours.get(id) ?? [])].filter((other) => side.has(other));
        if (near.length === 0) return position.get(id) ?? 0;
        return near.reduce((sum, other) => sum + (position.get(other) ?? 0), 0) / near.length;
      };
      const sorted = (current[index] ?? []).toSorted((a, b) => weight(a) - weight(b));
      sorted.forEach((id, place) => position.set(id, place / sorted.length));
      current = current.map((column, place) => (place === index ? sorted : column));
    }
  }
  return current;
}

function place(groups: readonly Group[], columns: readonly (readonly string[])[], flow: Flow): GraphLayout {
  const byId = new Map(groups.map((group) => [group.id, group]));
  const members = (column: readonly string[]) =>
    column.map((id) => byId.get(id)).filter((group) => group !== undefined);
  const heights = columns.map((column) =>
    members(column).reduce((sum, group) => sum + group.height + groupGap, -groupGap),
  );
  const height = Math.max(0, ...heights);
  const nodes: PlacedNode[] = [];
  const frames: (Box & { readonly screen: string })[] = [];
  columns.forEach((column, index) => {
    const x = margin + index * (nodeWidth + groupPadding * 2 + columnGap);
    let y = margin + (height - (heights[index] ?? 0)) / 2;
    for (const group of members(column)) {
      const grouped = group.members.length > 1;
      if (grouped) {
        frames.push({ screen: group.id, x, y, width: nodeWidth + groupPadding * 2, height: group.height });
      }
      let top = y + (grouped ? groupPadding : 0);
      for (const node of group.members) {
        const own = nodeHeight(node);
        nodes.push({ node, x: x + groupPadding, y: top, width: nodeWidth, height: own });
        top += own + stateGap;
      }
      y += group.height + groupGap;
    }
  });
  return {
    width: margin * 2 + columns.length * (nodeWidth + groupPadding * 2 + columnGap) - columnGap,
    height: height + margin * 2,
    nodes,
    groups: frames,
    edges: edgesOf(flow, nodes),
  };
}

function edgesOf(flow: Flow, nodes: readonly PlacedNode[]): readonly PlacedEdge[] {
  const byId = new Map(nodes.map((placed) => [placed.node.id, placed]));
  return flow.nodes.flatMap((node) =>
    node.go.flatMap((transition, index) => {
      const from = byId.get(node.id);
      const to = byId.get(transition.to);
      if (from === undefined || to === undefined) return [];
      const row = from.y + headHeight + (index + 0.5) * rowHeight;
      return [{ from: node.id, to: transition.to, transition, path: path(from, row, to) }];
    }),
  );
}

/**
 * 앞으로 가는 선은 오른쪽에서 나가 왼쪽으로 들어온다. 되돌아가는 선은 왼쪽에서 나가 오른쪽으로 들어오고,
 * 같은 열 안의 선은 오른쪽으로 나갔다 오른쪽으로 돌아온다. 어느 선도 노드 뒤를 지나가며 시작하지 않는다.
 */
function path(from: Box, row: number, to: Box): string {
  const head = to.y + headHeight / 2;
  const leaves = to.x < from.x ? -1 : 1;
  const arrives = to.x > from.x ? -1 : 1;
  const start = leaves === 1 ? from.x + from.width : from.x;
  const end = arrives === 1 ? to.x + to.width : to.x;
  const pull =
    to.x === from.x ? 36 + Math.min(60, Math.abs(head - row) / 8) : Math.max(48, Math.abs(end - start) / 2);
  const round = (value: number) => Math.round(value * 10) / 10;
  return [
    `M${round(start)} ${round(row)}`,
    `C${round(start + pull * leaves)} ${round(row)}`,
    `${round(end + pull * arrives)} ${round(head)}`,
    `${round(end)} ${round(head)}`,
  ].join(' ');
}
