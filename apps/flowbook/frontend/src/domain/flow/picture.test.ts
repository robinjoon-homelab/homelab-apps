import { describe, expect, it } from 'vitest';
import { flow, memoFlow, node, transition } from '../../test-support/flows';
import type { Filter, Near } from './filter';
import { everything, firstLook } from './filter';
import type { Flow } from './flow';
import type { Picture } from './picture';
import { findingsOn, pictureOf } from './picture';

const look = (extra: Partial<Filter> = {}, selected = 'list', all: Flow = memoFlow) =>
  pictureOf(all, { ...firstLook, ...extra }, selected);
const near = (direction: Near['direction'], reach: Near['reach']) => ({ near: { direction, reach } });
const cards = (picture: Picture) => picture.cards.map((card) => card.node.id);
const card = (picture: Picture, id: string) => {
  const found = picture.cards.find((candidate) => candidate.node.id === id);
  if (found === undefined) throw new Error(`${id} 카드가 없다`);
  return found;
};
/** `출발>도착` 모양의 선. 합친 이동이 여럿이면 수를 붙인다. */
const lines = (picture: Picture) =>
  picture.cards.flatMap(({ node: from, links }) =>
    links.map(({ to, moves }) => `${from.id}>${to}${moves.length > 1 ? ` ${moves.length}` : ''}`),
  );
const hidden = (picture: Picture, id: string) =>
  card(picture, id).hidden.map((move) => `${move.from.id}/${move.transition.id}`);

describe('상태 접기', () => {
  it('처음에는 상태를 접어 화면 카드 하나로 보인다', () => {
    const picture = look();
    expect(cards(picture)).toEqual([
      'start',
      'signed-in',
      'list',
      'form',
      'save',
      'confirm',
      'can-delete',
      'limit',
      'end',
    ]);
    expect(picture.total).toBe(12);
    expect(card(picture, 'list')).toMatchObject({ states: 1, expanded: false });
    expect(card(picture, 'list').folded.map(({ id }) => id)).toEqual(['list-empty']);
    expect(card(picture, 'save').states).toBe(0);
  });

  it('접힌 상태의 이동은 주인 화면의 이동이 되고 같은 두 카드 사이는 하나로 합친다', () => {
    const picture = look();
    const [write] = card(picture, 'list').links;
    expect(write?.to).toBe('form');
    expect(write?.moves.map((move) => `${move.from.id}/${move.transition.id}`)).toEqual([
      'list/write',
      'list-empty/first',
    ]);
    // 접힌 상태로 들어가는 이동도 주인 화면으로 간다.
    expect(lines(picture)).toContain('confirm>list 2');
    // 접힌 화면 안에서만 오가는 이동은 그리지도, 가렸다고 하지도 않는다.
    expect(lines(picture)).not.toContain('form>form');
    expect(hidden(picture, 'form')).toEqual([]);
  });

  it('한 화면만 펼치면 그 화면의 상태만 따로 보인다', () => {
    const picture = look({ expanded: ['form'] });
    expect(cards(picture)).toContain('saving');
    expect(cards(picture)).not.toContain('list-empty');
    expect(card(picture, 'form')).toMatchObject({ states: 1, expanded: true, folded: [] });
    expect(card(picture, 'saving')).toMatchObject({ group: 'form', states: 0 });
    expect(lines(picture)).toContain('form>saving');
  });

  it('고른 상태는 접혀 있어도 보이고 나머지는 접힌 채로 있다', () => {
    const all = flow([
      node('home', 'SCREEN', [transition('load', 'loading')]),
      node('loading', 'STATE', [transition('fail', 'failed')], { screen: 'home' }),
      node('failed', 'STATE', [transition('retry', 'loading')], { screen: 'home' }),
    ]);
    const picture = look({}, 'failed', all);
    expect(cards(picture)).toEqual(['home', 'failed']);
    expect(card(picture, 'home').folded.map(({ id }) => id)).toEqual(['loading']);
    expect(lines(picture)).toEqual(['home>failed', 'failed>home']);
  });

  it('모두 펼치면 노드를 하나도 빼지 않고, 없는 노드로 가는 이동도 남긴다', () => {
    const picture = look(everything);
    expect(cards(picture).toSorted()).toEqual(memoFlow.nodes.map(({ id }) => id).toSorted());
    expect(picture.cards.flatMap((shown) => shown.hidden)).toEqual([]);
    expect(card(picture, 'list').links.find(({ lost }) => lost)?.to).toBe('nowhere');
  });

  it('주인 화면이 없는 상태는 혼자 보인다', () => {
    const all = flow([node('alone', 'STATE', [transition('self', 'alone')], { screen: 'gone' })]);
    expect(lines(look({}, '', all))).toEqual(['alone>alone']);
  });

  it('합친 선의 지적을 그 이동에서 찾는다', () => {
    const [write] = card(look(), 'list').links;
    const findings = [
      { rule: 'A', at: ['list-empty', 'first'], values: [] },
      { rule: 'B', at: ['list', 'ask'], values: [] },
    ];
    expect(write && findingsOn(write, findings).map(({ rule }) => rule)).toEqual(['A']);
  });
});

describe('고른 화면 주변만 보기', () => {
  it('나가는 쪽 한 단계만 남기고 나머지 이동은 가렸다고 알린다', () => {
    const picture = look(near('out', 1), 'confirm');
    expect(cards(picture)).toEqual(['list', 'confirm']);
    // 되돌아가는 이동은 고른 화면에서 나가는 것이 아니라 가린다. 도착이 없는 이동은 빈틈이라 가리지 않는다.
    expect(lines(picture)).toEqual(['list>nowhere', 'confirm>list 2']);
    expect(hidden(picture, 'list')).toEqual([
      'list/write',
      'list/ask',
      'list/ask-limit',
      'list/leave',
      'list-empty/first',
    ]);
  });

  it('들어오는 쪽과 양쪽, 단계의 수를 가려낸다', () => {
    expect(cards(look(near('in', 1), 'form'))).toEqual(['list', 'form', 'save']);
    expect(cards(look(near('in', 2), 'form'))).toEqual([
      'signed-in',
      'list',
      'form',
      'save',
      'confirm',
      'can-delete',
      'limit',
    ]);
    expect(cards(look(near('both', 1), 'save'))).toEqual(['list', 'form', 'save']);
    expect(cards(look(near('out', 'all'), 'start'))).toHaveLength(9);
  });

  it('상태를 펼쳐도 단계가 바뀌지 않고, 상태를 골라도 화면 전체의 주변을 본다', () => {
    const folded = look(near('out', 1), 'form');
    const open = look({ ...near('out', 1), expanded: 'all' }, 'form');
    const screens = (picture: Picture) => [...new Set(picture.cards.map(({ group }) => group))];
    expect(screens(open)).toEqual(screens(folded));
    expect(screens(look(near('out', 1), 'saving'))).toEqual(screens(folded));
    expect(cards(look(near('out', 1), 'saving'))).toContain('saving');
  });

  it('떨어진 단계를 열로 삼고 양쪽에서 닿으면 가까운 쪽을 따른다', () => {
    const { ranks } = look(near('both', 2), 'form');
    expect(ranks?.get('form')).toBe(0);
    expect(ranks?.get('save')).toBe(1);
    expect(ranks?.get('signed-in')).toBe(-2);
  });
});

describe('사람이 누르는 이동만 보기', () => {
  it('누르는 이동만 남기고 이어지지 않는 노드를 숨기되 시작과 고른 노드는 남긴다', () => {
    const picture = look({ onlyPressed: true }, 'save');
    expect(cards(picture)).toEqual([
      'start',
      'list',
      'form',
      'save',
      'confirm',
      'can-delete',
      'limit',
      'end',
    ]);
    const kinds = picture.cards.flatMap(({ links }) =>
      links.flatMap(({ moves }) => moves.map((move) => move.transition.by)),
    );
    expect(new Set(kinds)).toEqual(new Set(['USER']));
    expect(hidden(picture, 'save')).toEqual(['save/saved', 'save/failed']);
  });

  it('펼친 화면에서 이어지지 않는 상태는 접힌 것처럼 주인 화면에 합친다', () => {
    const all = flow([
      node('home', 'SCREEN', [transition('load', 'loading', { by: 'SYSTEM' }), transition('go', 'other')]),
      node('loading', 'STATE', [], { screen: 'home' }),
      node('other', 'SCREEN'),
    ]);
    const picture = look({ onlyPressed: true, expanded: 'all' }, 'home', all);
    expect(cards(picture)).toEqual(['home', 'other']);
    expect(card(picture, 'home').folded.map(({ id }) => id)).toEqual(['loading']);
  });
});

describe('길 보기', () => {
  const route = { from: 'list', to: 'save' };

  it('지나는 노드만 순서대로 보이고 상태도 따로 보인다', () => {
    const picture = look({ route });
    expect(cards(picture)).toEqual(['list', 'form', 'saving', 'save']);
    expect(picture.cards.map(({ order }) => order)).toEqual([1, 2, 3, 4]);
    expect(lines(picture)).toEqual(['list>form', 'form>saving', 'saving>save']);
    expect(hidden(picture, 'form')).toEqual(['form/back']);
  });

  it('고른 노드가 길에 없거나 길이 없으면 길로 거르지 않는다', () => {
    expect(cards(look({ route }, 'limit'))).toHaveLength(9);
    expect(cards(look({ route: { from: 'end', to: 'start' } }))).toHaveLength(9);
  });
});
