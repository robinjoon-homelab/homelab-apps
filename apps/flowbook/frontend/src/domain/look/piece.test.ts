import { describe, expect, it } from 'vitest';
import { readPiece } from './piece';

describe('예외 조각 읽기', () => {
  it.each([
    ['circle 40', { shape: 'circle', width: 40, height: 40, radius: 0 }],
    ['ellipse 60 40', { shape: 'ellipse', width: 60, height: 40, radius: 0 }],
    ['rect 60 40 8', { shape: 'rect', width: 60, height: 40, radius: 8 }],
    ['line 60', { shape: 'line', width: 60 }],
    ['circle', { shape: 'circle', width: 24, height: 24 }],
  ])('도형 %s', (content, expected) => {
    expect(readPiece({ kind: 'SHAPE', content })).toMatchObject(expected);
  });

  it('상자는 뒤의 값을 생략할 수 있다', () => {
    expect(readPiece({ kind: 'BOX', content: '80 40 8' })).toMatchObject({
      width: 80,
      height: 40,
      radius: 8,
    });
    expect(readPiece({ kind: 'BOX', content: '80' })).toMatchObject({ width: 80, height: 80, radius: 0 });
  });

  it('아이콘만 24칸에 맞춘다', () => {
    expect(readPiece({ kind: 'ICON', content: 'M4 4h16' })).toEqual({ kind: 'path', d: 'M4 4h16', box: 24 });
    expect(readPiece({ kind: 'VECTOR', content: 'M0 0L9 9' })).toEqual({ kind: 'path', d: 'M0 0L9 9' });
  });

  it.each([
    ['SHAPE', 'star 40'],
    ['SHAPE', 'circle 40 40'],
    ['SHAPE', 'constructor'],
    ['SHAPE', 'rect 99999'],
    ['BOX', ''],
    ['BOX', '10 url(x)'],
    ['VECTOR', '<script>'],
    ['ICON', 'heart'],
    ['MAP', '1'],
  ])('읽을 수 없는 값은 원문을 남긴다: %s %s', (kind, content) => {
    expect(readPiece({ kind, content })).toEqual({ kind: 'unreadable', text: `${kind} ${content}` });
  });
});
