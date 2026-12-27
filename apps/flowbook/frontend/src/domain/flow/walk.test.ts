import { describe, expect, it } from 'vitest';
import { flow, memoFlow, node, transition } from '../../test-support/flows';
import { firstNode, nodeOf } from './flow';
import type { Place } from './walk';
import { follow, placeAt, survivingTrail } from './walk';

/** 이동 ID를 차례로 따라간 자리. */
function walk(from: string, ...ids: readonly string[]): Place {
  return ids.reduce(
    (place, id) => {
      const next = memoFlow.nodes.flatMap(({ go }) => go).find((candidate) => candidate.id === id);
      const moved = next === undefined ? null : follow(memoFlow, place, next);
      if (moved === null) throw new Error(`${id}로 갈 수 없다`);
      return moved;
    },
    placeAt(memoFlow, from),
  );
}
const layers = (place: Place) => place.layers.map((layer) => `${layer.opening} ${layer.node}`);

describe('이동 따라가기', () => {
  it('처음에는 시작에서 가장 가까운 화면을 연다', () => {
    expect(firstNode(memoFlow)?.id).toBe('list');
    expect(firstNode(flow([]))).toBeUndefined();
    expect(firstNode(flow([node('start', 'START')]))?.id).toBe('start');
  });

  it('새 화면으로 가면 보던 화면을 바꾼다', () => {
    expect(walk('list', 'write')).toEqual({
      at: 'form',
      via: 'write',
      layers: [{ node: 'form', opening: 'PAGE' }],
    });
  });

  it('팝업은 이전 화면 위에 쌓고 닫으면 이전 화면으로 돌아간다', () => {
    expect(layers(walk('list', 'ask'))).toEqual(['PAGE list', 'POPUP confirm']);
    expect(layers(walk('list', 'ask', 'keep'))).toEqual(['PAGE list']);
  });

  it('팝업의 상태가 바뀌어도 팝업은 열려 있고, 닫으며 아래 화면의 다른 상태로 갈 수 있다', () => {
    expect(layers(walk('list', 'ask', 'delete'))).toEqual(['PAGE list', 'POPUP confirm-busy']);
    expect(layers(walk('list', 'ask', 'delete', 'deleted'))).toEqual(['PAGE list-empty']);
  });

  it('처리에서는 보던 화면을 남기고 갈래를 고른 뒤에 바꾼다', () => {
    const waiting = walk('list', 'write', 'submit', 'send');
    expect(waiting.at).toBe('save');
    expect(layers(waiting)).toEqual(['PAGE saving']);
    expect(layers(walk('list', 'write', 'submit', 'send', 'saved'))).toEqual(['PAGE list']);
    expect(layers(walk('list', 'write', 'submit', 'send', 'failed'))).toEqual(['PAGE form']);
  });

  it('판단을 거쳐 열려도 시트로 열리고, 원래 화면으로 돌아온 갈래는 시트가 아니다', () => {
    expect(layers(walk('list', 'ask-limit', 'allowed'))).toEqual(['PAGE list', 'SHEET limit']);
    expect(layers(walk('list', 'ask-limit', 'refused'))).toEqual(['PAGE list-empty']);
  });

  it('그 자리에서 바뀌는 이동은 도착 화면이 겹친 곳까지만 닫는다', () => {
    const inPlace = (id: string, to: string) => transition(id, to, { open: 'IN_PLACE' });
    const nested = flow([
      node('home', 'SCREEN', [transition('sheet', 'sheet', { open: 'SHEET' })]),
      node('home-empty', 'STATE', [], { screen: 'home', state: 'EMPTY' }),
      node('sheet', 'SCREEN', [transition('popup', 'popup', { open: 'POPUP' })]),
      node('popup', 'SCREEN', [
        inPlace('busy', 'popup-busy'),
        inPlace('refresh', 'sheet'),
        inPlace('clear', 'home-empty'),
        inPlace('away', 'help'),
      ]),
      node('popup-busy', 'STATE', [], { screen: 'popup', state: 'SUBMITTING' }),
      node('help', 'SCREEN'),
    ]);
    const start = placeAt(nested, 'popup');
    expect(layers(start)).toEqual(['PAGE home', 'SHEET sheet', 'POPUP popup']);
    const after = (id: string) => {
      const next = nodeOf(nested, 'popup')?.go.find((candidate) => candidate.id === id);
      const moved = next && follow(nested, start, next);
      return moved ? layers(moved) : [];
    };
    expect(after('busy')).toEqual(['PAGE home', 'SHEET sheet', 'POPUP popup-busy']);
    expect(after('refresh')).toEqual(['PAGE home', 'SHEET sheet']);
    expect(after('clear')).toEqual(['PAGE home-empty']);
    expect(after('away')).toEqual(['PAGE help']);
  });

  it('끝에 닿으면 화면을 모두 닫는다', () => {
    expect(walk('list', 'leave')).toMatchObject({ at: 'end', layers: [] });
  });

  it('도착 노드가 없으면 가지 않는다', () => {
    const lost = nodeOf(memoFlow, 'list')?.go.find(({ id }) => id === 'lost');
    expect(lost && follow(memoFlow, placeAt(memoFlow, 'list'), lost)).toBeNull();
  });
});

describe('바로 열기', () => {
  it('팝업으로 열리는 화면은 연 화면 위에 띄운다', () => {
    expect(layers(placeAt(memoFlow, 'confirm-busy'))).toEqual(['PAGE list', 'POPUP confirm-busy']);
    expect(layers(placeAt(memoFlow, 'limit'))).toEqual(['PAGE list', 'SHEET limit']);
    expect(layers(placeAt(memoFlow, 'form'))).toEqual(['PAGE form']);
  });

  it('처리나 판단이 연 팝업도 그 앞에서 보던 화면 위에 띄운다', () => {
    const checked = flow([
      node('home', 'SCREEN', [transition('ask', 'check')]),
      node('check', 'PROCESS', [transition('ok', 'allowed', { by: 'SYSTEM' })]),
      node('allowed', 'DECISION', [
        transition('yes', 'popup', { by: 'SYSTEM', open: 'POPUP' }),
        transition('no', 'help', { by: 'SYSTEM' }),
      ]),
      node('popup', 'SCREEN', [transition('again', 'allowed', { open: 'IN_PLACE' })]),
      node('help', 'SCREEN'),
    ]);
    expect(layers(placeAt(checked, 'popup'))).toEqual(['PAGE home', 'POPUP popup']);
    expect(layers(placeAt(checked, 'help'))).toEqual(['PAGE help']);
  });

  it('팝업이 서로를 열어도 끝난다', () => {
    const looped = flow([
      node('a', 'SCREEN', [transition('to-b', 'b', { open: 'POPUP' })]),
      node('b', 'SCREEN', [transition('to-a', 'a', { open: 'POPUP' })]),
    ]);
    expect(layers(placeAt(looped, 'a'))).toEqual(['PAGE a', 'POPUP b', 'POPUP a']);
  });

  it('흐름이 바뀌어 없어진 노드는 지나온 길에서 뺀다', () => {
    const changed = flow(memoFlow.nodes.filter(({ id }) => id !== 'list'));
    const trail = [walk('list'), walk('list', 'ask'), walk('list', 'write')];
    expect(survivingTrail(changed, trail)).toEqual([
      { at: 'confirm', via: 'ask', layers: [{ node: 'confirm', opening: 'PAGE' }] },
      { at: 'form', via: 'write', layers: [{ node: 'form', opening: 'PAGE' }] },
    ]);
  });
});
