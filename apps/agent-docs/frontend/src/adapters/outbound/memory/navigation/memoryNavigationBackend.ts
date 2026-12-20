import type { AgentDocument } from '../../../../domain/document/document';
import { backlinkTargets } from '../../../../domain/navigation/backlinks';
import type { NavigationDocument } from '../../../../domain/navigation/navigation';
import type { MemoryStore } from '../shared/store';
import type { MemoryNavigationBackend, MemoryNavigationState } from './MemoryNavigationGateway';

export function memoryNavigationState(): MemoryNavigationState {
  return { visits: new Map(), favorites: new Map() };
}

/** Live documents of authorized spaces that still exist; archived spaces stay readable, the trash does not. */
function visibleDocuments(store: MemoryStore): AgentDocument[] {
  return [...store.documents.values()].filter(
    (document) =>
      document.trashedAt === null &&
      store.permissionIn(document.space.id) !== null &&
      store.spaces.some((space) => space.id === document.space.id),
  );
}

function entry(store: MemoryStore, document: AgentDocument): NavigationDocument {
  const space = store.spaces.find((candidate) => candidate.id === document.space.id) ?? document.space;
  return {
    id: document.id,
    spaceId: space.id,
    spaceSlug: space.slug,
    spaceName: space.name,
    path: document.path,
    type: document.type ?? 'doc',
    title: document.title,
  };
}

export function memoryNavigationBackend(store: MemoryStore): MemoryNavigationBackend {
  return {
    userId: () => store.me.userId,
    now: () => Date.now(),
    visible: () => visibleDocuments(store).map((document) => entry(store, document)),
    backlinks: (id) => {
      const origin = typeof window === 'undefined' ? null : window.location.origin;
      return visibleDocuments(store)
        .filter((document) => backlinkTargets(document.blocks, origin).has(id))
        .map((document) => entry(store, document));
    },
  };
}
