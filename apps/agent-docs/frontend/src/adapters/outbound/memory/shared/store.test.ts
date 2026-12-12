import { expect, it } from 'vitest';
import { seededStore } from './seed';

it('reports each changed document once, after the write that changed it has finished', async () => {
  const store = seededStore();
  // Each public notification must describe a completed write, irrespective of document order.
  const notifications: { title: string | undefined; hasThreads: boolean }[] = [];
  const stop = store.onDocumentChange((id) => {
    notifications.push({
      title: store.documents.get(id)?.title,
      hasThreads: !!store.threads.get(id)?.length,
    });
  });
  const architecture = store.document('doc-arch');

  store.documents.set('doc-arch', { ...architecture, title: '바뀐 제목' });
  store.threads.set('doc-arch', []);
  store.threads.set('doc-setup', []);
  expect(notifications).toEqual([]);

  await Promise.resolve();
  expect(notifications).to.have.deep.members([
    { title: '바뀐 제목', hasThreads: false },
    { title: '설치 안내', hasThreads: false },
  ]);

  stop();
  notifications.length = 0;
  store.documents.delete('doc-setup');
  await Promise.resolve();
  expect(notifications).toEqual([]);
});

it('does not replay writes made before anyone listened', async () => {
  const store = seededStore();
  store.documents.set('doc-setup', store.document('doc-setup'));
  let title = '편집 중인 제목';
  store.onDocumentChange((id) => {
    title = store.document(id).title;
  });

  await Promise.resolve();

  expect(title).toBe('편집 중인 제목');
});
