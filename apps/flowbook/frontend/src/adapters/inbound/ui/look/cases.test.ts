// @vitest-environment jsdom
import { describe, expect, it } from 'vitest';
import cases from '../../../../../../look/cases.json';
import type { InputType, PartInput } from '../../../../domain/kit/kit';
import { canMarkHost } from '../../../../domain/look/allowed';
import { filterMarkup } from '../../../../domain/look/markup';
import { filterCss } from '../../../../domain/look/style';
import { isUsableToken } from '../../../../domain/look/value';
import { parseMarkup } from './parseMarkup';

/*
 * 서버와 함께 읽는 판정 사례. 서버는 저장을 막고 웹은 걸러내므로, 서버가 거절하는 것 가운데 웹이 그대로 그려도 되는
 * 것이 있다. 그런 사례에는 cases.json에 까닭이 적혀 있다.
 */

interface Refused {
  readonly value: string;
  readonly drawn?: string;
}

const tokens = new Set(cases.tokens);
const inputs: readonly PartInput[] = cases.part.inputs.map((input) => ({
  name: input.name,
  type: input.type as InputType,
  options: input.options ?? [],
  required: false,
}));

const removedFromHtml = (html: string) => {
  const { root, removed } = filterMarkup(parseMarkup(html), { inputs }, tokens);
  return root === null || removed.length > 0;
};
const removedFromCss = (css: string) => filterCss(css, tokens).removed.length > 0;

describe.each([
  ['HTML', cases.html, removedFromHtml],
  ['CSS', cases.css, removedFromCss],
] as const)('%s 사례', (_, { pass, refuse }, removed) => {
  it.each(pass)('받음: %s', (value) => {
    expect(removed(value)).toBe(false);
  });

  it.each(refuse as readonly Refused[])('거절: $value', ({ value, drawn }) => {
    expect(removed(value)).toBe(drawn === undefined);
  });
});

describe('토큰 값 사례', () => {
  const values = Object.values(cases.tokenValues);

  it.each(values.flatMap(({ pass }) => pass))('받음: %s', (value) => {
    expect(isUsableToken('t', value)).toBe(true);
  });
});

describe('호스트 속성이 되는 입력값 이름', () => {
  it.each(cases.hostInputs.pass)('받음: %s', (name) => {
    expect(canMarkHost(name)).toBe(true);
  });

  it.each(cases.hostInputs.refuse)('거절: %s', (name) => {
    expect(canMarkHost(name)).toBe(false);
  });
});
