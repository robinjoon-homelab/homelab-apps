import { describe, expect, it } from 'vitest';
import { simulateAgentEdit } from '../adapters/outbound/memory/document/MemoryDocumentGateway';
import { seededStore } from '../adapters/outbound/memory/shared/seed';
import { emptyEditStatistics } from '../domain/statistics/statistics';
import { fakeServicesOf } from './fakeServices';

function fake() {
  const store = seededStore();
  return { store, services: fakeServicesOf(store, 'Asia/Seoul') };
}

/** The store reports changes after the request's synchronous work, like an event arriving after a commit. */
const settled = (): Promise<void> => new Promise((resolve) => setTimeout(resolve, 0));

describe('fake services', () => {
  it('signals an open document when an agent edits it, and stops after the page closes', async () => {
    const { store, services } = fake();
    const visible = new Map<string, string>();
    const watch = (id: string) =>
      services.documentEvents.watch(id, () => {
        const doc = store.document(id);
        const paragraph = doc.blocks.find((block) => block.type === 'paragraph');
        visible.set(id, paragraph?.text ?? doc.title);
      });
    const stop = watch('doc-arch');
    watch('doc-setup');
    expect(visible.get('doc-arch')).toContain('헥사고날 아키텍처');
    expect(visible.get('doc-setup')).toBeTruthy();
    visible.set('doc-setup', '편집 중인 설치 안내');

    simulateAgentEdit(store, 'doc-arch', 'p1archintr', '에이전트가 고친 문장');
    await settled();
    expect(visible.get('doc-arch')).toBe('에이전트가 고친 문장');
    expect(visible.get('doc-setup')).toBe('편집 중인 설치 안내');

    stop();
    visible.delete('doc-arch');
    simulateAgentEdit(store, 'doc-arch', 'p1archintr', '닫힌 뒤의 수정');
    await settled();
    expect(visible.has('doc-arch')).toBe(false);
    expect(visible.get('doc-setup')).toBe('편집 중인 설치 안내');
  });

  it('signals the document when one of its threads changes', async () => {
    const { store, services } = fake();
    let reactions: readonly string[] = [];
    services.documentEvents.watch('doc-arch', () => {
      reactions = store.findThread('th-cell').reactions?.map((reaction) => reaction.emoji) ?? [];
    });
    expect(reactions).not.toContain('👍');

    await services.threads.react('th-cell', '👍', true);
    await settled();

    expect(reactions).toContain('👍');
  });

  it('saves a quick memo where the editor reads it', async () => {
    const { services } = fake();

    const id = await services.navigation.writeMemo({
      opId: 'op-memo',
      blockId: 'memoblock1',
      space: 'personal',
      path: '메모/2026-11-16-a1',
      text: '장보기',
    });

    const memo = await services.documents.get(id);
    expect([memo.space.slug, memo.path, memo.blocks.map((block) => block.id)]).toEqual([
      'personal',
      '메모/2026-11-16-a1',
      ['memoblock1'],
    ]);
  });

  it('keeps unsupported import and export visibly failing and invents no statistics', async () => {
    const { services } = fake();

    await expect(services.portability.exportZip(null)).rejects.toThrow('서버 연결이 필요합니다');
    await expect(services.portability.importFolder('personal', 'Markdown', [])).rejects.toThrow(
      '서버 연결이 필요합니다',
    );
    expect(await services.statistics.get('doc-arch')).toEqual(emptyEditStatistics());
  });
});
