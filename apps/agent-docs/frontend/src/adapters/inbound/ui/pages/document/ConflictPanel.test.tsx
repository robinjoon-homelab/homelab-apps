// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it } from 'vitest';
import type { FlowDesignBlock } from '../../../../../domain/document/designBlock';
import { newElement } from '../../../../../domain/flow/flow';
import { flowScreen } from '../../../../../test-support/fixtures';
import { ConflictPanel } from './ConflictPanel';

afterEach(cleanup);

const onResolve = (): Promise<void> => Promise.resolve();

describe('conflict version previews', () => {
  it('shows the name and description of both versions of a design block', () => {
    const mine: FlowDesignBlock = {
      id: 'd000000001',
      type: 'flowDesign',
      design: { id: 'annot', kind: 'annotation', name: '저장 버튼', description: '내 **설명**' },
    };
    render(
      <ConflictPanel
        mine={[mine]}
        conflicts={[
          {
            blockId: mine.id,
            currentHash: '12345678',
            current: { ...mine, design: { ...mine.design, description: '현재 **설명**' } },
            currentMarkdown: '```flow-design\n{}\n```',
          },
        ]}
        onResolve={onResolve}
      />,
    );

    expect(screen.getByText('저장 버튼 내 **설명**').tagName).toBe('PRE');
    expect(screen.getByText('저장 버튼 현재 **설명**').tagName).toBe('PRE');
  });

  it('shows the label, value and description of both versions of a legacy element', () => {
    const mine = {
      ...newElement('e000000001', 'button', 390, 844),
      label: '저장',
      value: '',
      desc: '내 설명',
    };
    render(
      <ConflictPanel
        mine={[mine]}
        conflicts={[
          {
            blockId: mine.id,
            currentHash: '12345678',
            current: { ...mine, desc: '현재 설명' },
            currentMarkdown: null,
          },
        ]}
        onResolve={onResolve}
      />,
    );

    expect(screen.getByText('저장 내 설명').tagName).toBe('PRE');
    expect(screen.getByText('저장 현재 설명').tagName).toBe('PRE');
  });

  it.each(['- 서버에 남은 내용', ''])(
    'keeps the markdown fallback %j when no current block exists',
    (currentMarkdown) => {
      const { container } = render(
        <ConflictPanel
          mine={[]}
          conflicts={[{ blockId: 'p000000001', currentHash: null, current: null, currentMarkdown }]}
          onResolve={onResolve}
        />,
      );

      expect(Array.from(container.querySelectorAll('pre'), (preview) => preview.textContent)).toEqual([
        '(내 쪽에서 삭제함)',
        currentMarkdown,
      ]);
    },
  );

  it('preserves both deletion labels when neither version exists', () => {
    render(
      <ConflictPanel
        mine={[]}
        conflicts={[{ blockId: 'p000000001', currentHash: null, current: null, currentMarkdown: null }]}
        onResolve={onResolve}
      />,
    );

    expect(screen.getByText('(내 쪽에서 삭제함)').tagName).toBe('PRE');
    expect(screen.getByText('(삭제됨)').tagName).toBe('PRE');
  });

  it('keeps an empty current block instead of replacing it with markdown or a deletion label', () => {
    const mine = flowScreen('p000000001', '내 내용');
    const { container } = render(
      <ConflictPanel
        mine={[mine]}
        conflicts={[
          {
            blockId: mine.id,
            currentHash: '12345678',
            current: { ...mine, desc: '' },
            currentMarkdown: '이전 내용',
          },
        ]}
        onResolve={onResolve}
      />,
    );

    expect(Array.from(container.querySelectorAll('pre'), (preview) => preview.textContent)).toEqual([
      '내 내용',
      '',
    ]);
  });
});

it('requires both content and order decisions and offers the same bulk actions for both sides', () => {
  const mine = [flowScreen('p000000001', '한글'), flowScreen('p000000002', '둘')];
  const remote = [...mine].reverse();
  render(
    <ConflictPanel
      mine={mine}
      orderConflict={remote}
      conflicts={mine.map((block) => ({
        blockId: block.id,
        currentHash: 'abc',
        current: { ...block, desc: block.desc + ' 수정' },
        currentMarkdown: null,
      }))}
      onResolve={onResolve}
    />,
  );
  const confirm = screen.getByRole<HTMLButtonElement>('button', { name: '선택대로 저장' });
  expect(confirm.disabled).toBe(true);
  for (const radio of screen.getAllByRole('radio', { name: /내 버전/ })) fireEvent.click(radio);
  expect(confirm.disabled).toBe(true);
  fireEvent.click(screen.getByRole('radio', { name: /현재 순서/ }));
  expect(confirm.disabled).toBe(false);
  fireEvent.click(screen.getByRole('button', { name: '모두 내 버전으로' }));
  expect(screen.getAllByRole('radio', { name: /내 (순서|버전)/, checked: true })).toHaveLength(3);
  fireEvent.click(screen.getByRole('button', { name: '모두 현재 버전으로' }));
  expect(screen.getAllByRole('radio', { name: /현재 (순서|저장된 버전)/, checked: true })).toHaveLength(3);
});
