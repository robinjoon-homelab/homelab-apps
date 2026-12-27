import { describe, expect, it } from 'vitest';
import { body, flow, memoFlow, node, part, transition } from '../../test-support/flows';
import type { Filter } from './filter';
import { firstLook, showingNode, withStates } from './filter';
import type { Flow } from './flow';
import { shortestRoute } from './route';

const walked = (all: Flow, from: string, to: string, onlyPressed = false) =>
  shortestRoute(all, from, to, onlyPressed)?.map((step) => step.transition.id);

describe('길 찾기', () => {
  it('지나는 상태까지 따라 이동이 가장 적은 길을 찾는다', () => {
    expect(walked(memoFlow, 'list', 'save')).toEqual(['write', 'submit', 'send']);
    expect(walked(memoFlow, 'start', 'end')).toEqual(['open', 'no']);
  });

  it('화면을 고르면 그 화면 자체를 뜻하고 상태도 출발과 도착이 된다', () => {
    expect(walked(memoFlow, 'confirm', 'list-empty')).toEqual(['delete', 'deleted']);
    expect(walked(memoFlow, 'confirm', 'list')).toEqual(['keep']);
    expect(walked(memoFlow, 'list-empty', 'form')).toEqual(['first']);
  });

  it('사람이 누르는 이동만으로 찾으면 시스템이 넘기는 길은 없다고 한다', () => {
    expect(walked(memoFlow, 'list', 'save', true)).toBeUndefined();
    expect(walked(memoFlow, 'list', 'saving', true)).toEqual(['write', 'submit']);
  });

  it('상태에서는 그 상태에 보이는 버튼이 있을 때만 주인 화면의 이동을 쓴다', () => {
    const nodes = [
      node('list', 'SCREEN', [transition('write', 'form')]),
      node('empty', 'STATE', [], { screen: 'list' }),
      node('form', 'SCREEN'),
    ];
    const button = (extra = {}) => body([part('new', 'button', { go: ['write'], ...extra })]);
    expect(walked(flow(nodes), 'empty', 'form')).toBeUndefined();
    expect(walked(flow(nodes, { empty: button() }), 'empty', 'form')).toEqual(['write']);
    expect(walked(flow(nodes, { empty: button({ hidden: true }) }), 'empty', 'form')).toBeUndefined();
    expect(walked(flow(nodes, { empty: button({ state: 'DISABLED' }) }), 'empty', 'form')).toBeUndefined();
  });

  it('길이 없거나 노드가 없으면 없다고 하고, 출발이 도착이면 비어 있다', () => {
    expect(walked(memoFlow, 'end', 'list')).toBeUndefined();
    expect(walked(memoFlow, 'list', 'nowhere')).toBeUndefined();
    expect(walked(memoFlow, 'list', 'list')).toEqual([]);
  });

  it('아주 긴 길도 찾는다', () => {
    const count = 20_000;
    const chain = Array.from({ length: count }, (_, index) =>
      node(`n${index}`, 'SCREEN', index + 1 < count ? [transition('next', `n${index + 1}`)] : []),
    );
    expect(walked(flow(chain), 'n0', `n${count - 1}`)).toHaveLength(count - 1);
  });
});

describe('필터 맞추기', () => {
  const onRoute: Filter = { ...firstLook, route: { from: 'list', to: 'save' } };

  it('길 밖의 노드를 고르면 길을 거두고, 길 위의 노드는 그대로 둔다', () => {
    expect(showingNode(memoFlow, onRoute, 'saving')).toBe(onRoute);
    expect(showingNode(memoFlow, onRoute, 'limit').route).toBeUndefined();
  });

  it('길이 없다는 답은 어디를 골라도 남기고, 없어진 노드를 잇는 길은 거둔다', () => {
    const none = { ...firstLook, route: { from: 'end', to: 'list' } };
    expect(showingNode(memoFlow, none, 'form')).toBe(none);
    const gone = { ...firstLook, route: { from: 'list', to: 'gone' } };
    expect(showingNode(memoFlow, gone, 'list').route).toBeUndefined();
  });

  it('모두 펼친 채 하나만 접으면 나머지는 펼쳐 둔다', () => {
    expect(withStates(memoFlow, { ...firstLook, expanded: 'all' }, 'form', false).expanded).toEqual([
      'list',
      'confirm',
      'limit',
    ]);
    expect(withStates(memoFlow, firstLook, 'form', true).expanded).toEqual(['form']);
  });
});
