import { describe, expect, it } from 'vitest';
import { flow, memoFlow, node, transition } from '../../test-support/flows';
import { everything, firstLook } from './filter';
import type { Flow } from './flow';
import { layOut, triggerOf } from './layout';
import { pictureOf } from './picture';

/** 거르지 않은 그래프. */
const whole = (all: Flow) => layOut(pictureOf(all, everything, ''));
const layout = whole(memoFlow);
const at = (id: string) => {
  const found = layout.cards.find(({ card }) => card.node.id === id);
  if (found === undefined) throw new Error(`${id}가 없다`);
  return found;
};

describe('그래프 배치', () => {
  it('모든 노드를 한 번씩 놓고 서로 겹치지 않는다', () => {
    expect(layout.cards.map(({ card }) => card.node.id).toSorted()).toEqual(
      memoFlow.nodes.map(({ id }) => id).toSorted(),
    );
    for (const a of layout.cards) {
      expect(a.x).toBeGreaterThanOrEqual(0);
      expect(a.x + a.width).toBeLessThanOrEqual(layout.width);
      expect(a.y + a.height).toBeLessThanOrEqual(layout.height);
      for (const b of layout.cards) {
        if (a === b) continue;
        const apart =
          a.x + a.width <= b.x || b.x + b.width <= a.x || a.y + a.height <= b.y || b.y + b.height <= a.y;
        expect(apart, `${a.card.node.id}와 ${b.card.node.id}`).toBe(true);
      }
    }
  });

  it('앞으로 가는 이동은 왼쪽에서 오른쪽으로 놓는다', () => {
    expect(at('start').x).toBeLessThan(at('signed-in').x);
    expect(at('signed-in').x).toBeLessThan(at('list').x);
    expect(at('list').x).toBeLessThan(at('form').x);
    expect(at('form').x).toBeLessThan(at('save').x);
  });

  it('상태는 주인 화면과 같은 열에서 바로 아래에 둔다', () => {
    expect(at('list-empty').x).toBe(at('list').x);
    expect(at('list-empty').y).toBeGreaterThan(at('list').y);
  });

  it('되돌아가는 선은 왼쪽에서 나가고 같은 열의 선은 오른쪽으로 돌아온다', () => {
    const ends = (id: string) => {
      const edge = layout.edges.find(({ link }) => link.moves[0]?.transition.id === id);
      const numbers = [...(edge?.path.matchAll(/-?[\d.]+/g) ?? [])].map(Number);
      return { start: numbers[0], end: numbers.at(-2) };
    };
    const right = (id: string) => at(id).x + at(id).width;
    expect(ends('write')).toEqual({ start: right('list'), end: at('form').x });
    expect(ends('back')).toEqual({ start: at('form').x, end: right('list') });
    expect(ends('submit')).toEqual({ start: right('form'), end: right('saving') });
  });

  it('도착 노드가 없는 이동은 선을 그리지 않는다', () => {
    expect(layout.edges.map(({ link }) => link.to)).not.toContain('nowhere');
    expect(layout.edges).toHaveLength(memoFlow.nodes.flatMap(({ go }) => go).length - 1);
  });

  it('시작이 없거나 비어 있거나 돌고 도는 흐름도 놓는다', () => {
    expect(whole(flow([])).cards).toEqual([]);
    const ring = whole(
      flow([
        node('a', 'SCREEN', [transition('ab', 'b')]),
        node('b', 'SCREEN', [transition('ba', 'a'), transition('bb', 'b')]),
        node('alone', 'STATE', [], { screen: 'gone' }),
      ]),
    );
    expect(ring.cards).toHaveLength(3);
    expect(ring.edges).toHaveLength(3);
  });

  it('주변을 보면 떨어진 단계가 열이 된다', () => {
    const near = layOut(pictureOf(memoFlow, { ...firstLook, near: { direction: 'both', reach: 1 } }, 'form'));
    const left = (id: string) => near.cards.find(({ card }) => card.node.id === id)?.x ?? Number.NaN;
    expect(new Set(near.cards.map(({ x }) => x)).size).toBeLessThanOrEqual(3);
    expect(left('form')).toBeLessThan(left('save'));
  });

  it('길은 위에서 아래로, 왼쪽 열부터 순서대로 놓는다', () => {
    const route = layOut(pictureOf(memoFlow, { ...firstLook, route: { from: 'start', to: 'save' } }, 'form'));
    const read = route.cards.toSorted((a, b) => a.x - b.x || a.y - b.y).map(({ card }) => card.order);
    expect(read).toEqual([1, 2, 3, 4, 5, 6]);
  });

  it('합친 선은 누르는 이동이 섞여 있으면 누르는 선으로 그리고 수를 카드 밖에 적는다', () => {
    const folded = layOut(pictureOf(memoFlow, firstLook, ''));
    const edge = folded.edges.find(({ from, link }) => from === 'confirm' && link.to === 'list');
    const from = folded.cards.find(({ card }) => card.node.id === 'confirm');
    expect(edge && triggerOf(edge.link)).toBe('USER');
    expect(edge?.start.x).toBeLessThan(from?.x ?? 0);
  });
});
