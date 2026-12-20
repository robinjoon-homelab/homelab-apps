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

describe('fake backlinks and personal lists', () => {
  it('lists linking documents of archived spaces but not those in the trash', async () => {
    const { documents, navigation, spaces } = preview();
    await spaces.update('agent-docs', { archived: true });

    const archived = await navigation.backlinks('doc-setup');
    expect(archived.documents.map((entry) => [entry.id, entry.spaceSlug])).toEqual([
      ['doc-arch', 'agent-docs'],
    ]);

    await navigation.recordView('doc-arch');
    await documents.trash('doc-arch');
    expect((await navigation.backlinks('doc-setup')).total).toBe(0);
    expect((await navigation.recent()).total).toBe(0);
  });

  it('counts canonical document paths and excludes unauthorized referring docs', async () => {
    const { store, navigation } = preview();
    store.me = { ...store.me, owner: false };
    store.spaces = store.spaces.map((space) =>
      space.id === 'space-agent' ? { ...space, permission: 'read' as const } : space,
    );
    const setupDoc = store.document('doc-setup');
    store.documents.set('doc-arch', {
      ...store.document('doc-arch'),
      blocks: [
        {
          id: 'link000001',
          type: 'paragraph',
          text: `[설정](/s/agent-docs/d/${setupDoc.id}#block-p1)`,
          hash: 'h1',
        },
      ],
    });
    store.spaces = [
      ...store.spaces,
      {
        id: 'space-secret',
        slug: 'secret',
        name: '비밀',
        description: '',
        links: [],
        createdAt: '2026-01-01T00:00:00Z',
        archivedAt: null,
        lastActivityAt: null,
        documentCount: 1,
      },
    ];
    store.documents.set('doc-secret', {
      ...setupDoc,
      id: 'doc-secret',
      space: { id: 'space-secret', slug: 'secret', name: '비밀' },
      path: 'secret',
      title: '비밀 문서',
      blocks: [{ id: 'sec0000001', type: 'paragraph', text: `[설정](doc:${setupDoc.id})`, hash: 'h2' }],
    });

    const backlinks = await navigation.backlinks(setupDoc.id);
    expect(backlinks.documents.map((entry) => entry.id)).toEqual(['doc-arch']);
  });

  it('shows a viewed document under its current space name', async () => {
    const { navigation, spaces } = preview();
    await navigation.recordView('doc-setup');
    await spaces.update('agent-docs', { name: '에이전트 문서' });

    const recent = await navigation.recent();

    expect(recent.documents.map((entry) => [entry.id, entry.spaceName])).toEqual([
      ['doc-setup', '에이전트 문서'],
    ]);
  });
});
