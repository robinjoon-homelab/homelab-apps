// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import type { Comparison } from '../../../../../application/document/documentUseCases';
import type { Block } from '../../../../../domain/document/block';
import type { DesignObject } from '../../../../../domain/document/designBlock';
import type { ChangeKind } from '../../../../../domain/document/document';
import { blocksEqual } from '../../../../../domain/document/block';
import { HistoryBlocks } from './HistoryBlocks';

afterEach(cleanup);

function design(id: string, fields: DesignObject): Block {
  return { id, type: 'flowDesign', design: { id, ...fields } };
}

function loginScreen(description: string, guide: string): Block {
  return design('screen0001', {
    kind: 'screen',
    code: 'L-01',
    name: '로그인',
    entry: '첫 화면',
    description,
    root: {
      kind: 'box',
      id: 'canvas',
      name: '화면',
      layout: { mode: 'free' },
      children: [{ kind: 'text', id: 'guide', name: '안내 문구', text: guide }],
    },
  });
}

function comparison(from: readonly Block[], to: readonly Block[]): Comparison {
  const change = (blockId: string, kind: ChangeKind, before: Block | null, after: Block | null) => ({
    blockId,
    change: kind,
    before,
    after,
  });
  return {
    fromBlocks: from,
    toBlocks: to,
    diff: {
      from: 1,
      to: 2,
      unified: '',
      changes: [
        ...to.flatMap((after) => {
          const before = from.find((block) => block.id === after.id);
          if (before === undefined) return [change(after.id, 'added', null, after)];
          return blocksEqual(before, after) ? [] : [change(after.id, 'modified', before, after)];
        }),
        ...from
          .filter((before) => !to.some((block) => block.id === before.id))
          .map((before) => change(before.id, 'removed', before, null)),
      ],
    },
  };
}

function show(from: readonly Block[], to: readonly Block[]) {
  return render(
    <HistoryBlocks
      comparison={comparison(from, to)}
      onlyChanged={false}
      initialRevision={false}
      againstCurrent
    />,
  );
}

/** The row whose title names the block, so a match in another block does not count. */
function row(name: string): HTMLElement {
  const found = screen.getByRole('heading', { name: new RegExp(name) }).closest('article');
  if (found === null) throw new Error(`no row for ${name}`);
  return found;
}

it('keeps a long value folded until it is opened', () => {
  const long = `${'긴 설명입니다. '.repeat(60)}마지막 문장`;
  show([loginScreen('짧은 설명', '안내')], [loginScreen(long, '안내')]);

  expect(screen.queryByText(/마지막 문장/)).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: '펼치기' }));
  expect(screen.getByText(/마지막 문장/)).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: '접기' }));
  expect(screen.queryByText(/마지막 문장/)).toBeNull();
});

it('shows where two long values part even while they are folded', () => {
  const start = `${'같은 앞부분입니다. '.repeat(60)}\n둘째 줄\n셋째 줄\n넷째 줄\n다섯째 줄\n`;
  show([loginScreen(`${start}예전 결말`, '안내')], [loginScreen(`${start}새 결말과 덧붙인 문장`, '안내')]);

  expect(screen.getAllByRole('button', { name: '펼치기' })).toHaveLength(2);
  expect(screen.getByText(/예전 결말/)).toBeTruthy();
  expect(screen.getByText(/새 결말과 덧붙인 문장/)).toBeTruthy();
});

it('shows many changes of one block in steps instead of all at once', () => {
  const many = (word: string): Block =>
    design('screen0001', {
      kind: 'screen',
      code: 'L-01',
      name: '목록',
      root: {
        kind: 'box',
        id: 'canvas',
        name: '화면',
        children: Array.from({ length: 120 }, (_, index) => ({
          kind: 'text',
          id: `row${index}`,
          name: `줄 ${index}`,
          text: `${word} ${index}`,
        })),
      },
    });
  show([many('이전')], [many('다음')]);

  expect(screen.getByText('다음 0')).toBeTruthy();
  expect(screen.queryByText('다음 119')).toBeNull();
  const more = screen.getByRole('button', { name: '변경 90개 더 보기' });
  more.focus();
  fireEvent.click(more);
  expect(screen.getByText('다음 119')).toBeTruthy();
  expect(screen.queryByRole('button', { name: /더 보기/ })).toBeNull();
  // The button is gone, so a keyboard reader goes on from the first change it revealed.
  expect(document.activeElement?.textContent).toContain('다음 30');
  expect(document.activeElement?.textContent).not.toContain('다음 31');
});

it('shows the kind and source of a block this client cannot read', () => {
  const future = design('future0001', { kind: 'timeline', steps: ['첫 단계'] });
  show([], [future]);

  const unknown = row('timeline');
  fireEvent.click(within(unknown).getByRole('button', { name: /원문 보기/ }));
  expect(unknown.textContent).toContain('첫 단계');
});

it('points to the source for what a change of format leaves out', () => {
  const legacy: Block = {
    id: 'screen0001',
    type: 'flowScreen',
    screenId: 'L-01',
    name: '로그인',
    entry: '첫 화면',
    frame: null,
    frameW: null,
    frameH: null,
    desc: '예전 설명',
  };
  show([legacy], [loginScreen('새 설명', '안내')]);

  const converted = within(row('로그인'));
  expect(converted.getByText('구형 화면')).toBeTruthy();
  expect(converted.getByText(/나머지는 원문에서 확인하세요/)).toBeTruthy();
  expect(converted.getAllByRole('button', { name: /원문 보기/ })).toHaveLength(2);
});
