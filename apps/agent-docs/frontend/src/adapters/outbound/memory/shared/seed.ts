import { SIGN_IN, inviteBlocks, signInBlocks } from './designSeed';
import { seedFlow } from './flowSeed';
import type { Block, StoredBlock } from '../../../../domain/document/block';
import type { AgentDocument } from '../../../../domain/document/document';
import type { Actor } from '../../../../domain/shared/actor';
import type { Comment, Thread } from '../../../../domain/thread/thread';
import { MemoryStore } from './store';

const DAY = 24 * 60 * 60 * 1000;
const HOUR = 60 * 60 * 1000;
const MINUTE = 60 * 1000;

function ago(ms: number): string {
  return new Date(Date.now() - ms).toISOString();
}

function inDays(days: number): string {
  return new Date(Date.now() + days * DAY).toISOString();
}

function hashed(blocks: Block[]): StoredBlock[] {
  return blocks.map((block, index) => ({ ...block, hash: (0x10000000 + index).toString(16) }));
}

const claude: Actor = {
  kind: 'agent',
  login: 'robinjoon',
  agent: { connectionId: 'conn-claude', clientName: 'Claude Code' },
};
const codex: Actor = {
  kind: 'agent',
  login: 'robinjoon',
  agent: { connectionId: 'conn-codex', clientName: 'Codex' },
};

const space = { id: 'space-agent', slug: 'agent-docs', name: 'Agent Docs' };

/** No document holds the path `design`, so the sidebar shows it as a folder. */
function signInDocument(): AgentDocument {
  return {
    id: 'doc-sign-in',
    space,
    path: 'design/sign-in',
    title: '로그인 화면 흐름',
    status: 'in_review',
    tags: ['기획', '로그인'],
    assignee: 'robinjoon',
    version: 15,
    revision: 15,
    createdAt: ago(10 * DAY),
    updatedAt: ago(2 * MINUTE),
    trashedAt: null,
    blocks: hashed(signInBlocks('GitHub 로그인 화면을 연다. 돌아오면 초대를 확인하고 L-02로 이동한다.')),
    blockChanges: [
      { blockId: SIGN_IN.button, actor: claude, revision: 15, at: ago(2 * MINUTE) },
      { blockId: SIGN_IN.invited, actor: codex, revision: 14, at: ago(40 * MINUTE) },
    ],
  };
}

function inviteDocument(): AgentDocument {
  return {
    id: 'doc-invite',
    space,
    path: 'design/sign-in/invite',
    title: '초대 수락 화면 흐름',
    status: 'confirmed',
    tags: ['기획'],
    assignee: null,
    version: 4,
    revision: 4,
    createdAt: ago(8 * DAY),
    updatedAt: ago(3 * DAY),
    trashedAt: null,
    blocks: hashed(inviteBlocks()),
    blockChanges: [],
  };
}

function comment(id: string, author: Actor, body: string, createdAt: string): Comment {
  return { id, author, body, createdAt, editedAt: null, deleted: false };
}

function seedThreads(store: MemoryStore): void {
  const human = store.actor;
  const attached = {
    documentId: 'doc-sign-in',
    resolution: { state: 'attached' },
    author: human,
    linkedRevisions: [],
  } as const;
  const threads: Thread[] = [
    {
      ...attached,
      id: 'th-button',
      anchoredRevision: 14,
      anchor: { kind: 'block', blockId: SIGN_IN.button, quote: 'GitHub로 계속하기' },
      status: 'answered',
      comments: [
        comment('cm-1', human, '@Claude 돌아온 뒤 어디로 가는지도 적어 줄래?', ago(30 * MINUTE)),
        comment('cm-2', claude, '이동할 화면을 적었습니다. rev 15를 확인해 주세요.', ago(2 * MINUTE)),
      ],
      linkedRevisions: [15],
      createdAt: ago(30 * MINUTE),
      updatedAt: ago(2 * MINUTE),
      claim: null,
      reactions: [{ actor: claude, emoji: '👀' }],
      suggestions: [],
    },
    {
      ...attached,
      id: 'th-screen',
      anchoredRevision: 15,
      anchor: { kind: 'block', blockId: SIGN_IN.invited, quote: '로그인 완료' },
      status: 'open',
      comments: [comment('cm-3', human, '첫 로그인이면 어느 화면으로 가나요?', ago(5 * HOUR))],
      createdAt: ago(5 * HOUR),
      updatedAt: ago(5 * HOUR),
    },
    {
      ...attached,
      id: 'th-doc',
      anchoredRevision: 14,
      anchor: { kind: 'document' },
      status: 'resolved',
      comments: [comment('cm-5', human, '전체적으로 좋습니다.', ago(3 * DAY))],
      createdAt: ago(3 * DAY),
      updatedAt: ago(3 * DAY),
    },
  ];
  store.threads.set('doc-sign-in', threads);
  store.threads.set('doc-invite', []);
}

function seedRevisions(store: MemoryStore, document: AgentDocument): void {
  const revisions = [
    {
      revision: document.revision - 1,
      actor: store.actor,
      blocks: hashed(signInBlocks('GitHub 로그인 화면을 연다.')),
      summary: '초안 작성',
      source: 'web' as const,
      changedBlockIds: [],
      threadIds: [],
      createdAt: ago(2 * HOUR),
      metadata: {},
    },
    {
      revision: document.revision,
      actor: claude,
      blocks: document.blocks,
      summary: '로그인 뒤 이동할 화면 추가',
      source: 'mcp' as const,
      changedBlockIds: [SIGN_IN.button],
      threadIds: ['th-button'],
      createdAt: ago(HOUR),
      metadata: {
        name: '로그인 결과 보강',
        codeReferences: [{ repository: 'robinjoon/agent-docs', commit: null, pullRequest: 1 }],
      },
    },
  ];
  store.revisions.set(
    document.id,
    revisions.map(({ metadata, blocks, ...meta }) => ({
      meta: { ...metadata, ...meta },
      snapshot: {
        ...metadata,
        revision: meta.revision,
        title: document.title,
        path: document.path,
        status: document.status,
        tags: document.tags,
        assignee: document.assignee,
        blocks,
        actor: meta.actor,
        createdAt: meta.createdAt,
      },
    })),
  );
}

/** Sample workspace for local preview: two spaces, screen flows of both formats, threads, tokens. */
export function seededStore(): MemoryStore {
  const store = new MemoryStore({
    userId: 'user-1',
    login: 'robinjoon',
    name: 'Robin',
    avatarUrl: 'https://github.com/robinjoon.png?size=40',
    owner: true,
  });
  store.spaces = [
    {
      ...space,
      description: '에이전트와 함께 쓰는 화면 흐름 기획',
      links: [
        { kind: 'github_repository', value: 'robinjoon/agent-docs' },
        { kind: 'local_path', value: '/Users/robin/IdeaProjects/agent-docs' },
      ],
      createdAt: ago(12 * DAY),
      archivedAt: null,
      lastActivityAt: ago(2 * MINUTE),
      documentCount: 3,
      agentGuide: null,
      agentGuideIssue: null,
    },
    {
      id: 'space-life',
      slug: 'personal',
      name: '개인 기획',
      description: '',
      links: [],
      createdAt: ago(20 * DAY),
      archivedAt: null,
      lastActivityAt: ago(6 * DAY),
      documentCount: 0,
      agentGuide: null,
      agentGuideIssue: null,
    },
  ];
  const signIn = signInDocument();
  store.documents.set(signIn.id, signIn);
  store.documents.set('doc-invite', inviteDocument());
  seedRevisions(store, signIn);
  seedThreads(store);
  const spaceName = { slug: space.slug, name: space.name };
  store.inbox = [
    {
      id: 'in-1',
      kind: 'reply',
      space: spaceName,
      documentId: signIn.id,
      documentTitle: signIn.title,
      threadId: 'th-button',
      commentId: 'cm-2',
      actor: claude,
      excerpt: '이동할 화면을 적었습니다. rev 15를 확인해 주세요.',
      createdAt: ago(2 * MINUTE),
      readAt: null,
    },
    {
      id: 'in-2',
      kind: 'assigned_comment',
      space: spaceName,
      documentId: signIn.id,
      documentTitle: signIn.title,
      threadId: 'th-screen',
      commentId: 'cm-3',
      actor: codex,
      excerpt: '첫 로그인이면 어느 화면으로 가나요?',
      createdAt: ago(DAY),
      readAt: ago(DAY / 2),
    },
  ];
  store.activity = [
    {
      id: 'act-1',
      kind: 'revision',
      actor: claude,
      space: spaceName,
      documentId: signIn.id,
      documentTitle: signIn.title,
      threadId: null,
      revision: 15,
      summary: '로그인 뒤 이동할 화면 추가',
      at: ago(2 * MINUTE),
    },
    {
      id: 'act-2',
      kind: 'comment',
      actor: store.actor,
      space: spaceName,
      documentId: signIn.id,
      documentTitle: signIn.title,
      threadId: 'th-screen',
      revision: null,
      summary: '댓글: 첫 로그인이면 어느 화면으로 가나요?',
      at: ago(5 * HOUR),
    },
  ];
  store.accounts = [
    {
      id: 'a',
      name: 'Claude Code',
      clients: ['https://claude.ai/oauth/claude-code-client-metadata'],
      spaces: { 'space-agent': 'edit' },
    },
    {
      id: 'b',
      name: 'CI 문서 동기화',
      clients: ['script:conn-ci'],
      spaces: { 'space-agent': 'comment', 'space-life': 'comment' },
    },
  ];
  store.connections = [
    {
      id: 'conn-claude',
      kind: 'agent',
      name: 'Claude Code',
      clientId: 'https://claude.ai/oauth/claude-code-client-metadata',
      clientHost: 'claude.ai',

      createdAt: ago(10 * DAY),
      lastUsedAt: ago(2 * 60 * 1000),
      expiresAt: inDays(80),
      revokedAt: null,
    },
    {
      id: 'conn-ci',
      kind: 'script',
      name: 'CI 문서 동기화',
      clientId: null,
      clientHost: null,

      createdAt: ago(87 * DAY),
      lastUsedAt: ago(DAY),
      expiresAt: inDays(3),
      revokedAt: null,
    },
  ];
  store.oauthRequests.set('demo', {
    id: 'demo',
    client: {
      id: 'https://claude.ai/oauth/claude-code-client-metadata',
      name: 'Claude Code',
      host: 'claude.ai',
      kind: 'metadata_document',
    },
    redirectHost: 'localhost',
    requestedScope: 'edit',
    expiresAt: inDays(1 / 144),
  });
  seedFlow(store, signIn);
  return store;
}
