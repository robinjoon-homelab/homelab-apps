import { describe, expect, it } from 'vitest';
import { flowScreen, thread } from '../../test-support/fixtures';
import { commentParts } from './commentBody';
import { estimateRestore } from './restoreImpact';

describe('commentParts', () => {
  it('separates fenced code from inline lines and closes an open fence at the end', () => {
    expect(commentParts('see:\n```kotlin\nval a = 1\n```\ndone\n~~~\nopen')).toEqual([
      { kind: 'line', text: 'see:' },
      { kind: 'code', language: 'kotlin', code: 'val a = 1' },
      { kind: 'line', text: 'done' },
      { kind: 'code', language: '', code: 'open' },
    ]);
  });
});

describe('estimateRestore', () => {
  it('counts reverted blocks and open threads whose anchor would disappear', () => {
    const impact = estimateRestore(
      {
        from: 2,
        to: 5,
        unified: '',
        changes: [
          { blockId: 'aaaaaaaaaa', change: 'modified', before: null, after: null },
          { blockId: 'bbbbbbbbbb', change: 'added', before: null, after: null },
        ],
      },
      [flowScreen('aaaaaaaaaa', 'hello there')],
      [
        thread({ id: 'kept' }),
        thread({
          id: 'gone',
          anchor: { kind: 'text', blockId: 'bbbbbbbbbb', start: 0, end: 3, quote: 'new' },
        }),
        thread({
          id: 'quote-missing',
          anchor: { kind: 'text', blockId: 'aaaaaaaaaa', start: 0, end: 4, quote: 'bye' },
        }),
        thread({ id: 'resolved', status: 'resolved', anchor: { kind: 'block', blockId: 'bbbbbbbbbb' } }),
      ],
    );
    expect(impact).toEqual({ revertedBlocks: 2, detachedThreads: 2 });
  });
});
