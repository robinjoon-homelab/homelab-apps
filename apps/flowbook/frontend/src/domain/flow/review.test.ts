import { describe, expect, it } from 'vitest';
import { body, flow, node, part } from '../../test-support/flows';
import type { Kit, Part } from '../kit/kit';
import type { FlowElement } from './flow';
import { imageCount, mostlyImages, notedFindings, pointsToReview } from './review';

const kitPart = (id: string, role: string, ...inputs: Part['inputs']): Part => ({
  id,
  name: id,
  role,
  whenToUse: '',
  whenNotToUse: '',
  states: ['DEFAULT'],
  inputs,
  slots: [],
});
const photo = { name: 'photo', type: 'IMAGE', options: [], required: false } as const;
const title = { name: 'title', type: 'TEXT', options: [], required: false } as const;
const kit: Kit = {
  version: 1,
  releases: [],
  tokens: [],
  parts: [
    kitPart('picture', 'GROUP', photo, title),
    kitPart('gallery', 'MEDIA', photo, title),
    kitPart('text', 'BODY', title),
  ],
};
const image = { photo: { asset: 'a1' } };
const drawing = (el: string, reason = '없어서'): FlowElement => ({
  type: 'exception',
  el,
  reason,
  tried: [],
  pieces: [{ kind: 'IMAGE', content: 'a2' }],
  go: [],
  hidden: false,
});

describe('이미지로 대신한 화면', () => {
  it('글자 없이 이미지만 보이는 부품과 이미지 역할, 직접 넣은 이미지를 센다', () => {
    const count = (...elements: FlowElement[]) => imageCount(body(elements), kit);
    expect(count(part('a', 'picture', { inputs: image }))).toBe(1);
    expect(count(part('a', 'picture', { inputs: { ...image, title: '장보기' } }))).toBe(0);
    expect(count(part('a', 'gallery', { inputs: { ...image, title: '산책길' } }))).toBe(1);
    expect(count(part('a', 'picture'), part('b', 'text', { inputs: { title: '글' } }))).toBe(0);
    expect(count(drawing('x'), part('h', 'picture', { inputs: image, hidden: true }))).toBe(1);
  });

  it('보이는 것의 절반 이상이 이미지일 때만 고른다', () => {
    const one = [part('a', 'picture', { inputs: image })];
    expect(mostlyImages(body(one, 1), kit)).toBe(true);
    expect(mostlyImages(body(one, 2), kit)).toBe(true);
    expect(mostlyImages(body(one, 3), kit)).toBe(false);
    expect(mostlyImages(body([part('t', 'text')], 1), kit)).toBe(false);
  });
});

describe('사람이 볼 곳', () => {
  const picture = part('shot', 'picture', { inputs: image });
  const reviewed = flow(
    [
      node('list', 'SCREEN', [], { skips: [{ rule: 'EMPTY_STATE_MISSING', reason: '늘 있다' }] }),
      node('list-empty', 'STATE', [], { screen: 'list', state: 'EMPTY' }),
      node('photo', 'SCREEN'),
      node('photo-busy', 'STATE', [], { screen: 'photo', state: 'LOADING' }),
      node('save', 'PROCESS', [], { skips: [{ rule: 'FAILURE_MISSING', reason: '실패하지 않는다' }] }),
    ],
    {
      list: body([part('t', 'text'), drawing('chart')], 10, 1),
      'list-empty': body([part('t', 'text'), drawing('chart'), drawing('face', '빈 그림')], 10, 2),
      photo: body([picture], 1),
      'photo-busy': body([picture], 1),
    },
  );

  it('흐름 전체의 이미지 화면, 예외, 건너뛴 검사를 모으고 상태가 물려받은 것은 한 번만 적는다', () => {
    const { images, exceptions, skips } = pointsToReview(reviewed, kit);
    expect(images.map(({ node: { id }, images: count, total }) => [id, count, total])).toEqual([
      ['photo', 1, 1],
    ]);
    expect(exceptions.map(({ node: { id }, exception: { el, reason } }) => [id, el, reason])).toEqual([
      ['list', 'chart', '없어서'],
      ['list-empty', 'face', '빈 그림'],
    ]);
    expect(skips.map(({ node: { id }, reason }) => [id, reason])).toEqual([
      ['list', '늘 있다'],
      ['save', '실패하지 않는다'],
    ]);
  });

  it('지적의 종류를 잃지 않고 급한 순서로 잇는다', () => {
    const finding = (rule: string) => ({ rule, at: [], values: [] });
    const noted = notedFindings(
      flow(
        [],
        {},
        {
          warnings: [finding('W')],
          remaining: [finding('R')],
          violations: [finding('V')],
          gaps: [finding('G')],
        },
      ),
    );
    expect(noted.map(({ rule, kind }) => `${rule} ${kind}`)).toEqual([
      'G GAP',
      'V VIOLATION',
      'R REMAINING',
      'W WARNING',
    ]);
  });
});
