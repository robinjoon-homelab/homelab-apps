import type { Block, FlowScreenBlock, StoredBlock } from '../domain/document/block';
import type { AgentDocument, DocumentSummary } from '../domain/document/document';
import type { Actor } from '../domain/shared/actor';
import type { Thread } from '../domain/thread/thread';

export function human(login = 'octocat'): Actor {
  return { kind: 'human', login, agent: null };
}

export function agent(clientName = 'Claude Code', login = 'octocat'): Actor {
  return { kind: 'agent', login, agent: { connectionId: 'c-1', clientName } };
}

/** A legacy screen whose only text is the given description, so its preview reads as that text. */
export function flowScreen(id: string, desc: string, name = ''): FlowScreenBlock {
  return {
    id,
    type: 'flowScreen',
    screenId: 'M-01',
    name,
    entry: '',
    frame: null,
    frameW: null,
    frameH: null,
    desc,
  };
}

/** A whole legacy flow with one screen described by the given text. */
export function flowBody(desc: string): Block[] {
  return [
    { id: 'settings00', type: 'flowSettings', frame: 'phone', idPrefix: 'M', nextScreen: 2 },
    flowScreen('aaaaaaaaaa', desc, '새 화면'),
  ];
}

export function stored(block: Block, hash = '00000000'): StoredBlock {
  return { ...block, hash };
}

export function summary(overrides: Partial<DocumentSummary> = {}): DocumentSummary {
  return {
    id: 'doc-1',
    path: 'guides/setup',
    title: 'Setup',
    status: 'draft',
    tags: [],
    assignee: null,
    version: 1,
    revision: 1,
    updatedAt: '2026-10-18T09:00:00Z',
    updatedBy: human(),
    ...overrides,
  };
}

export function document(overrides: Partial<AgentDocument> = {}): AgentDocument {
  return {
    permission: 'owner',
    id: 'doc-1',
    space: { id: 'sp-1', slug: 'team', name: 'Team' },
    path: 'guides/setup',
    title: 'Setup',
    status: 'draft',
    tags: [],
    assignee: null,
    version: 3,
    revision: 3,
    createdAt: '2026-10-01T09:00:00Z',
    updatedAt: '2026-10-18T09:00:00Z',
    trashedAt: null,
    blocks: flowBody('hello').map((block) => stored(block)),
    blockChanges: [],
    ...overrides,
  };
}

export function thread(overrides: Partial<Thread> = {}): Thread {
  return {
    id: 'th-1',
    documentId: 'doc-1',
    anchor: { kind: 'block', blockId: 'aaaaaaaaaa', quote: 'hello' },
    resolution: { state: 'attached' },
    status: 'open',
    author: human(),
    comments: [],
    linkedRevisions: [],
    createdAt: '2026-10-18T09:00:00Z',
    updatedAt: '2026-10-18T09:00:00Z',
    ...overrides,
  };
}
