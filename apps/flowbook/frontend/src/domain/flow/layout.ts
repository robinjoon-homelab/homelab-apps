import type { Trigger } from './flow';
import type { Card, Link, Picture } from './picture';

/*
 * 그래프를 왼쪽에서 오른쪽으로 놓는다. 화면과 펼친 상태는 한 묶음으로 같은 열에 쌓는다.
 * 이동은 카드 안에 한 줄씩 적고 선은 그 줄에서 나간다. 선 위에 이름을 얹지 않아 겹쳐 읽을 일이 없다.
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
const countGap = 18;

export interface Box {
  readonly x: number;
  readonly y: number;
  readonly width: number;
  readonly height: number;
}

export interface PlacedCard extends Box {
  readonly card: Card;
}

export interface PlacedEdge {
  readonly from: string;
  readonly link: Link;
  readonly path: string;
  /** 선이 카드를 막 떠난 자리. 합친 이동의 수를 여기에 적는다. 줄마다 높이가 달라 서로 겹치지 않는다. */
  readonly start: { readonly x: number; readonly y: number };
}

export interface GraphLayout {
  readonly width: number;
  readonly height: number;
  readonly cards: readonly PlacedCard[];
  readonly groups: readonly (Box & { readonly screen: string })[];
  readonly edges: readonly PlacedEdge[];
}

interface Group {
  readonly id: string;
  readonly members: readonly Card[];
  readonly height: number;
}

/** 이동보다 먼저 적는 줄의 수. 상태가 있으면 접고 펴는 줄이 맨 위에 온다. */
const rowsBefore = (card: Card) => (card.states > 0 ? 1 : 0);

export function cardHeight(card: Card): number {
  const rows = rowsBefore(card) + card.links.length + (card.hidden.length > 0 ? 1 : 0);
  return headHeight + (rows === 0 ? 0 : rows * rowHeight + nodePadding);
}

/** 합친 선은 사람이 누르는 이동이 하나라도 있으면 누르는 선으로 그린다. */
export function triggerOf({ moves }: Link): Trigger {
  const kinds = moves.map((move) => move.transition.by);
  return kinds.includes('USER') ? 'USER' : (kinds[0] ?? 'SYSTEM');
}

export function layOut({ cards, ranks, route }: Pick<Picture, 'cards' | 'ranks' | 'route'>): GraphLayout {
  const groups = groupsOf(cards);
  const groupOf = new Map(cards.map((card) => [card.node.id, card.group]));
  const links = groups.map((group) => ({
    id: group.id,
    next: [
      ...new Set(
        group.members
          .flatMap((card) => card.links.map((link) => groupOf.get(link.to)))
          .filter((id) => id !== undefined && id !== group.id),
      ),
    ] as string[],
  }));
  const starts = cards.filter(({ node }) => node.kind === 'START').map((card) => card.group);
  const columns = ranks === undefined ? columnsOf(links, starts) : columnsBy(links, ranks);
  // 길은 지나는 순서대로 읽어야 해서 선이 엇갈려도 순서를 바꾸지 않는다.
  return place(groups, route === undefined ? ordered(columns, links) : columns, cards);
}

function groupsOf(cards: readonly Card[]): readonly Group[] {
  const members = new Map<string, Card[]>();
  for (const card of cards) members.set(card.group, [...(members.get(card.group) ?? []), card]);
  return [...members].map(([id, own]) => {
    const height = own.reduce((sum, card) => sum + cardHeight(card), (own.length - 1) * stateGap);
    return { id, members: own, height: height + (own.length > 1 ? groupPadding * 2 : 0) };
  });
}

interface Reach {
  readonly id: string;
  readonly next: readonly string[];
}

/** 정해 준 순서대로 열을 나눈다. */
function columnsBy(
  links: readonly Reach[],
  ranks: ReadonlyMap<string, number>,
): readonly (readonly string[])[] {
  const columns = new Map<number, string[]>();
  for (const { id } of links) {
    const rank = ranks.get(id) ?? 0;
    columns.set(rank, [...(columns.get(rank) ?? []), id]);
  }
  return [...columns].toSorted(([a], [b]) => a - b).map(([, column]) => column);
}

/** 되돌아가는 이동을 뺀 가장 긴 길의 길이로 열을 정한다. 시작에서 갈 수 없는 묶음도 빠뜨리지 않는다. */
function columnsOf(links: readonly Reach[], starts: readonly string[]): readonly (readonly string[])[] {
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
  links: readonly Reach[],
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

function place(
  groups: readonly Group[],
  columns: readonly (readonly string[])[],
  cards: readonly Card[],
): GraphLayout {
  const byId = new Map(groups.map((group) => [group.id, group]));
  const members = (column: readonly string[]) =>
    column.map((id) => byId.get(id)).filter((group) => group !== undefined);
  const heights = columns.map((column) =>
    members(column).reduce((sum, group) => sum + group.height + groupGap, -groupGap),
  );
  const height = Math.max(0, ...heights);
  const placed: PlacedCard[] = [];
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
      for (const card of group.members) {
        const own = cardHeight(card);
        placed.push({ card, x: x + groupPadding, y: top, width: nodeWidth, height: own });
        top += own + stateGap;
      }
      y += group.height + groupGap;
    }
  });
  return {
    width: margin * 2 + columns.length * (nodeWidth + groupPadding * 2 + columnGap) - columnGap,
    height: height + margin * 2,
    cards: placed,
    groups: frames,
    edges: edgesOf(cards, placed),
  };
}

function edgesOf(cards: readonly Card[], placed: readonly PlacedCard[]): readonly PlacedEdge[] {
  const byId = new Map(placed.map((box) => [box.card.node.id, box]));
  return cards.flatMap((card) =>
    card.links.flatMap((link, index) => {
      const from = byId.get(card.node.id);
      const to = byId.get(link.to);
      if (from === undefined || to === undefined) return [];
      const row = from.y + headHeight + (rowsBefore(card) + index + 0.5) * rowHeight;
      const x = to.x < from.x ? from.x - countGap : from.x + from.width + countGap;
      return [{ from: card.node.id, link, path: path(from, row, to), start: { x, y: row } }];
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
