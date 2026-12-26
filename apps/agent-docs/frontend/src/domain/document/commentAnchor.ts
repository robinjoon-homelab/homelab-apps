import type { Block } from './block';
import { blocksEqual } from './block';
export type CommentAnchorPreparation = 'ready' | 'save' | 'blocked';
/** Read-only viewers need no save; an unsaved body cannot be used as a server anchor. */
export function commentAnchorPreparation(input: {
  readonly writable: boolean;
  readonly base: readonly Block[];
  readonly current: readonly Block[];
}): CommentAnchorPreparation {
  if (input.writable) return 'save';
  const unchanged =
    input.base.length === input.current.length &&
    input.base.every((block, index) => {
      const current = input.current[index];
      return current !== undefined && blocksEqual(block, current);
    });
  return unchanged ? 'ready' : 'blocked';
}
