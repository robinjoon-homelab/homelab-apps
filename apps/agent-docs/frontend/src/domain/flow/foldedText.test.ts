import { expect, it } from 'vitest';
import { foldedText } from './foldedText';

const long = '가나다라마바사아자차'.repeat(40);

it('leaves a short text whole and cuts a long one after its beginning', () => {
  expect(foldedText('짧은 글')).toBe('짧은 글');
  expect(foldedText(long)).toBe(`${long.slice(0, 200)}…`);
  expect(foldedText('1\n2\n3\n4\n5\n6')).toBe('1\n2\n3\n4\n5…');
});

it('keeps the first difference of two long texts in view', () => {
  expect(foldedText(`${long}끝`, `${long}마침`)).toBe(`…${long.slice(-60)}끝`);
  expect(foldedText(long, `${long}마침`)).toBe(`…${long.slice(-60)}`);
  expect(foldedText(`${long}\n끝`, `${long}\n마침`)).toBe('…끝');
  expect(foldedText(`${long}\n`, `${long}\n마침`)).toBe(`…${long.slice(-59)}\n`);
  expect(foldedText(`처음${long}`, `다른${long}`)).toBe(`처음${long.slice(0, 198)}…`);
});

it('does not split a character that takes two code units', () => {
  const smile = '😀'.repeat(200);
  expect(foldedText(`${smile}a끝`, `${smile}a`)).toBe(`…${'😀'.repeat(30)}a끝`);
  expect(foldedText(`a${smile}`)).toBe(`a${'😀'.repeat(99)}…`);
});
