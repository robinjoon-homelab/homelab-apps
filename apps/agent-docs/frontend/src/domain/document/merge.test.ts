import { describe, expect, it } from 'vitest';
import { flowScreen } from '../../test-support/fixtures';
import { conflictingBlocks, hasOrderConflict, mergeAfterConflict } from './merge';

describe('three-way block merge', () => {
  it('preserves independent edits and remote insertions after their predecessor', () => {
    const base = [flowScreen('a', 'one'), flowScreen('b', 'two')];
    const mine = [flowScreen('a', 'mine'), flowScreen('b', 'two')];
    const theirs = [flowScreen('a', 'one'), flowScreen('c', 'new'), flowScreen('b', 'theirs')];
    expect(conflictingBlocks(base, mine, theirs)).toEqual([]);
    expect(mergeAfterConflict(base, mine, theirs, new Map())).toEqual([
      flowScreen('a', 'mine'),
      flowScreen('c', 'new'),
      flowScreen('b', 'theirs'),
    ]);
  });

  it('requires a choice for edit/delete conflicts in both directions', () => {
    const base = [flowScreen('a', 'old')];
    expect(conflictingBlocks(base, [], [flowScreen('a', 'new')])).toEqual(['a']);
    expect(conflictingBlocks(base, [flowScreen('a', 'new')], [])).toEqual(['a']);
    expect(mergeAfterConflict(base, [], [flowScreen('a', 'new')], new Map([['a', 'mine']]))).toEqual([]);
    expect(mergeAfterConflict(base, [flowScreen('a', 'new')], [], new Map([['a', 'theirs']]))).toEqual([]);
  });

  it('preserves a remote move and a local insertion with its predecessor', () => {
    const a = flowScreen('a', 'one');
    const b = flowScreen('b', 'two');
    const c = flowScreen('c', 'three');
    const added = flowScreen('x', 'local');
    expect(mergeAfterConflict([a, b, c], [a, added, b, c], [c, a, b], new Map())).toEqual([c, a, added, b]);
  });

  it('combines compatible moves and asks for a choice when the combined order cycles', () => {
    const a = flowScreen('a', 'a');
    const b = flowScreen('b', 'b');
    const c = flowScreen('c', 'c');
    const d = flowScreen('d', 'd');
    const base = [a, b, c, d];
    const mine = [b, a, c, d];
    const compatible = [a, b, d, c];
    const incompatible = [a, c, b, d];
    expect(hasOrderConflict(base, mine, compatible)).toBe(false);
    expect(mergeAfterConflict(base, mine, compatible, new Map())).toEqual([b, a, d, c]);
    expect(hasOrderConflict(base, mine, incompatible)).toBe(true);
    expect(mergeAfterConflict(base, mine, incompatible, new Map(), 'theirs')).toEqual(incompatible);
  });

  it('accepts identical concurrent edits', () => {
    expect(
      conflictingBlocks([flowScreen('a', 'old')], [flowScreen('a', 'same')], [flowScreen('a', 'same')]),
    ).toEqual([]);
  });
});
