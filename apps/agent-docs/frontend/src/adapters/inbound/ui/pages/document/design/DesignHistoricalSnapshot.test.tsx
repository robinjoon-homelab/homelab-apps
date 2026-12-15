// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { MemoryRouter, useLocation, useNavigate } from 'react-router';
import { afterEach, expect, it } from 'vitest';
import { ServicesProvider, useServices } from '../../../../../../config/ServicesContext';
import { createFakeServices } from '../../../../../../config/fakeServices';
import type { FlowDesignBlock } from '../../../../../../domain/document/designBlock';
import { flowAnchorSearch } from '../../../../../../domain/flow/flowAnchorLocation';
import { document as fixture, stored, thread } from '../../../../../../test-support/fixtures';
import { FlowSnapshot } from '../FlowThreadHistory';
import { DesignFlowDocument } from './DesignFlowDocument';

afterEach(cleanup);
function blocks(text: string): FlowDesignBlock[] {
  return [
    { type: 'flowDesign', id: 's', design: { kind: 'settings', modelVersion: 4, id: 'set', frame: 'phone' } },
    {
      type: 'flowDesign',
      id: 'page',
      design: {
        kind: 'screen',
        id: 'screen',
        name: '결제',
        root: { kind: 'instance', id: 'button', component: 'shared' },
      },
    },
    {
      type: 'flowDesign',
      id: 'shared',
      design: { kind: 'component', id: 'shared', root: { kind: 'text', id: 'label', text } },
    },
    {
      type: 'flowDesign',
      id: 'state-block',
      design: { kind: 'state', id: 'busy', screen: 'screen', name: '대기 중', changes: [] },
    },
    {
      type: 'flowDesign',
      id: 'ann',
      design: {
        kind: 'annotation',
        id: 'save',
        name: '결제 버튼',
        screen: 'screen',
        target: { owner: 'screen', node: 'button' },
      },
    },
  ];
}
function SnapshotPage() {
  const services = useServices();
  const navigate = useNavigate();
  const { search } = useLocation();
  const [session] = useState(() =>
    services.openEditor(
      fixture({
        type: 'flow',
        blocks: blocks('새 문구').map((block) => stored(block)),
      }),
    ),
  );
  if (search) return <DesignFlowDocument session={session} editable={false} onInput={() => undefined} />;
  const current = session.currentBlocks();
  return (
    <FlowSnapshot
      blocks={blocks('옛 문구')}
      current={current}
      blockId="ann"
      thread={thread({ anchor: { kind: 'block', blockId: 'ann', viewedStateId: 'state-block' } })}
      revision={4}
      onClose={() => undefined}
      onSelectScreen={(id, state) => {
        const destination = flowAnchorSearch(current, id, search, state);
        if (destination) void navigate({ search: destination });
      }}
      threadCard={<p>이전 안내입니다.</p>}
      threads={[]}
      onInfo={() => undefined}
      onComments={() => undefined}
      onPanelCollapse={() => undefined}
    />
  );
}

it('renders the historical revision’s component in the anchored state and returns to its current anchor', async () => {
  const { container } = render(
    <ServicesProvider services={createFakeServices()}>
      <MemoryRouter>
        <SnapshotPage />
      </MemoryRouter>
    </ServicesProvider>,
  );
  const canvas = container.querySelector('.design-canvas');
  expect(canvas?.textContent).toContain('옛 문구');
  expect(screen.queryByLabelText('테마 미리보기')).toBeNull();
  expect(canvas?.textContent).not.toContain('새 문구');
  expect(screen.getByText('새 문구')).toBeTruthy();
  expect(container.querySelector('[data-design-screen="screen"][data-design-state="busy"]')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: '현재 요소 보기' }));
  expect(await screen.findByRole('heading', { name: '결제 버튼' })).toBeDefined();
  expect(screen.getByRole('button', { name: '결제' }).getAttribute('aria-pressed')).toBe('true');
  expect(screen.getByLabelText<HTMLSelectElement>('상태').value).toBe('state-block');
  expect(screen.getByText('새 문구')).toBeDefined();
  expect(screen.getByLabelText<HTMLSelectElement>('테마 미리보기').value).toBe('');
  expect(screen.queryByText('옛 문구')).toBeNull();
});
