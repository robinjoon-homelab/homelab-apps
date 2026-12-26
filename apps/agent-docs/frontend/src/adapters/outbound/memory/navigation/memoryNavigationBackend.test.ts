import { describe, expect, it } from 'vitest';
import { MemoryDocumentGateway } from '../document/MemoryDocumentGateway';
import { seededStore } from '../shared/seed';
import { MemorySpaceGateway } from '../space/MemorySpaceGateway';
import { MemoryNavigationGateway } from './MemoryNavigationGateway';
import { memoryNavigationBackend, memoryNavigationState } from './memoryNavigationBackend';

function preview() {
  const store = seededStore();
  const documents = new MemoryDocumentGateway(store);
  const navigation = new MemoryNavigationGateway(memoryNavigationState(), memoryNavigationBackend(store));
  return { store, documents, navigation, spaces: new MemorySpaceGateway(store) };
}

describe('fake personal lists', () => {
  it('keeps documents of archived spaces but not those in the trash', async () => {
    const { documents, navigation, spaces } = preview();
    await navigation.recordView('doc-sign-in');
    await navigation.favorite('doc-sign-in', true);
    await spaces.update('agent-docs', { archived: true });

    expect((await navigation.recent()).documents.map((entry) => entry.id)).toEqual(['doc-sign-in']);
    expect((await navigation.favorites()).documents.map((entry) => entry.id)).toEqual(['doc-sign-in']);

    await documents.trash('doc-sign-in');
    expect((await navigation.recent()).total).toBe(0);
    expect((await navigation.favorites()).total).toBe(0);
  });

  it('leaves out a viewed document whose space the reader lost', async () => {
    const { store, navigation } = preview();
    await navigation.recordView('doc-sign-in');
    store.me = { ...store.me, owner: false };

    expect((await navigation.recent()).total).toBe(0);
  });

  it('shows a viewed document under its current space name', async () => {
    const { navigation, spaces } = preview();
    await navigation.recordView('doc-invite');
    await spaces.update('agent-docs', { name: '에이전트 문서' });

    const recent = await navigation.recent();

    expect(recent.documents.map((entry) => [entry.id, entry.spaceName])).toEqual([
      ['doc-invite', '에이전트 문서'],
    ]);
  });
});
