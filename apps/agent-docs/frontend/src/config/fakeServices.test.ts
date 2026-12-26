import { describe, expect, it } from 'vitest';
import { simulateAgentEdit } from '../adapters/outbound/memory/document/MemoryDocumentGateway';
import { SIGN_IN } from '../adapters/outbound/memory/shared/designSeed';
import { seededStore } from '../adapters/outbound/memory/shared/seed';
import { blockPlainText } from '../domain/document/blockText';
import { fakeServicesOf } from './fakeServices';

function fake() {
  const store = seededStore();
  return { store, services: fakeServicesOf(store) };
}

/** The store reports changes after the request's synchronous work, like an event arriving after a commit. */
const settled = (): Promise<void> => new Promise((resolve) => setTimeout(resolve, 0));

describe('fake services', () => {
  it('signals an open document when an agent edits it, and stops after the page closes', async () => {
    const { store, services } = fake();
    const visible = new Map<string, string>();
    const watch = (id: string) =>
      services.documentEvents.watch(id, () => {
        visible.set(id, store.document(id).blocks.map(blockPlainText).join('\n'));
      });
    const stop = watch('doc-sign-in');
    watch('doc-invite');
    expect(visible.get('doc-sign-in')).toContain('초대를 확인하고 L-02로 이동한다');
    expect(visible.get('doc-invite')).toBeTruthy();
    visible.set('doc-invite', '편집 중인 초대 화면');

    simulateAgentEdit(store, 'doc-sign-in', SIGN_IN.button, '에이전트가 고친 설명');
    await settled();
    expect(visible.get('doc-sign-in')).toContain('에이전트가 고친 설명');
    expect(visible.get('doc-invite')).toBe('편집 중인 초대 화면');

    stop();
    visible.delete('doc-sign-in');
    simulateAgentEdit(store, 'doc-sign-in', SIGN_IN.button, '닫힌 뒤의 수정');
    await settled();
    expect(visible.has('doc-sign-in')).toBe(false);
    expect(visible.get('doc-invite')).toBe('편집 중인 초대 화면');
  });

  it('signals the document when one of its threads changes', async () => {
    const { store, services } = fake();
    let reactions: readonly string[] = [];
    services.documentEvents.watch('doc-sign-in', () => {
      reactions = store.findThread('th-screen').reactions?.map((reaction) => reaction.emoji) ?? [];
    });
    expect(reactions).not.toContain('👍');

    await services.threads.react('th-screen', '👍', true);
    await settled();

    expect(reactions).toContain('👍');
  });
});
