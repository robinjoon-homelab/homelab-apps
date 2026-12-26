import { expect, it } from 'vitest';
import { flowScreen } from '../../../../test-support/fixtures';
import { toStoredBlock } from './mappers';

it('keeps the hash of a stored block and rejects a block of an ordinary document', () => {
  const stored = { ...flowScreen('scrn000001', '설명'), hash: 'abc' };
  expect(toStoredBlock(stored)).toEqual(stored);
  expect(() => toStoredBlock({ id: 'para000001', type: 'paragraph', text: '본문' })).toThrow();
});

it('reads only known space permissions and never upgrades an unknown grant', async () => {
  const { toPermission } = await import('./mappers');
  expect(['read', 'comment', 'edit', 'owner', 'future'].map(toPermission)).toEqual([
    'read',
    'comment',
    'edit',
    'owner',
    'read',
  ]);
  expect(toPermission(undefined)).toBeUndefined();
});
