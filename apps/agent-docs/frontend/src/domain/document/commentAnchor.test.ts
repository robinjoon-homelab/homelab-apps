import { expect, it } from 'vitest';
import { flowScreen } from '../../test-support/fixtures';
import { commentAnchorPreparation } from './commentAnchor';
it('uses the stored body without saving for commenters and read-only trashed owner or editor views', () => {
  const base = [flowScreen('a', 'stored body')];
  expect(commentAnchorPreparation({ writable: false, base, current: base })).toBe('ready');
  expect(commentAnchorPreparation({ writable: true, base, current: base })).toBe('save');
});
it('preserves an unsaved body and blocks unsafe anchors until it can be saved', () => {
  const base = [flowScreen('a', 'stored')];
  const current = [flowScreen('a', 'my unsaved text')];
  expect(commentAnchorPreparation({ writable: false, base, current })).toBe('blocked');
  expect(current).toEqual([flowScreen('a', 'my unsaved text')]);
});
