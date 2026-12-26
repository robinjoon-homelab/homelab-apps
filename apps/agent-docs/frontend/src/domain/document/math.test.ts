import { expect, it } from 'vitest';
import { parseInline, plainText, textRun } from './inline';
import { mathSpans } from './math';

it('keeps formula markup and TeX commands through the inline model', () => {
  const source = String.raw`값 $\frac{a*b}{c}$ 및 $$x^2$$`;
  expect(parseInline(source)).toEqual([textRun(source)]);
  expect(plainText(source)).toBe(source);
  expect(mathSpans(source).map((span) => span.source)).toEqual([String.raw`\frac{a*b}{c}`, 'x^2']);
});
