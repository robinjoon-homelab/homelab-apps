// @vitest-environment jsdom
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, expect, it } from 'vitest';
import { fakeServicesOf } from '../../../../../config/fakeServices';
import { ServicesProvider } from '../../../../../config/ServicesContext';
import type { SpaceGuide } from '../../../../../domain/space/space';
import { seededStore } from '../../../../outbound/memory/shared/seed';
import { AgentGuideSection } from './AgentGuideSection';

afterEach(cleanup);

async function show(agentGuide: SpaceGuide) {
  const store = seededStore();
  const [space] = store.spaces;
  if (!space) throw new Error('스페이스 예제가 필요합니다.');
  render(
    <MemoryRouter>
      <ServicesProvider services={fakeServicesOf(store)}>
        <AgentGuideSection space={{ ...space, agentGuide }} onSaved={() => undefined} />
      </ServicesProvider>
    </MemoryRouter>,
  );
  return screen.findByRole<HTMLSelectElement>('combobox', { name: '지침 문서' });
}

it('keeps showing an ordinary document chosen before, without a link that opens nowhere', async () => {
  const picker = await show({ documentId: 'ordinary', title: '작성 규칙', path: 'guide' });

  expect(picker.selectedOptions[0]?.textContent).toBe('작성 규칙 (guide)');
  expect(screen.queryByRole('link', { name: '작성 규칙' })).toBeNull();
  expect(screen.getByRole<HTMLButtonElement>('button', { name: '해제' }).disabled).toBe(false);
});

it('links a guide that opens here', async () => {
  const guide = { documentId: 'doc-invite', title: '초대 수락 화면 흐름', path: 'design/sign-in/invite' };
  const picker = await show(guide);

  expect(picker.value).toBe('doc-invite');
  expect(screen.getByRole('link', { name: guide.title }).getAttribute('href')).toBe(
    '/s/agent-docs/d/doc-invite',
  );
});
