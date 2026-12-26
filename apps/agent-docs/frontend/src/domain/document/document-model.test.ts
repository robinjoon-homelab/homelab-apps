import { describe, expect, it } from 'vitest';
import { flowScreen, stored, summary } from '../../test-support/fixtures';
import { newElement } from '../flow/flow';
import { blocksEqual } from './block';
import { buildDiffRows } from './diffView';
import { isValidPath, movedPath, normalizePath, parseTags } from './document';
import { mergeAfterConflict } from './merge';
import {
  breadcrumbOf,
  buildPathTree,
  descendantCount,
  isFolderOpen,
  isWithinPath,
  trashedTogether,
} from './pathTree';

describe('blocksEqual', () => {
  it('ignores the server hash and compares the states and actions of an element', () => {
    const button = {
      ...newElement('b000000001', 'button', 390, 844),
      states: ['기본'],
      actions: [{ when: '누르면', to: 'M-02', mode: 'page' as const }],
    };
    expect(blocksEqual(stored(button, 'abcd1234'), button)).toBe(true);
    expect(blocksEqual(button, { ...button, states: ['기본', '저장 중'] })).toBe(false);
    expect(blocksEqual(button, { ...button, actions: [{ when: '누르면', to: 'M-03', mode: 'page' }] })).toBe(
      false,
    );
  });
});

describe('mergeAfterConflict', () => {
  const base = [flowScreen('a', 'A'), flowScreen('b', 'B'), flowScreen('c', 'C')];

  it('takes each side that changed a block and the choice for conflicts', () => {
    const mine = [flowScreen('a', 'A mine'), flowScreen('b', 'B mine'), flowScreen('c', 'C')];
    const theirs = [flowScreen('a', 'A'), flowScreen('b', 'B theirs'), flowScreen('c', 'C theirs')];
    const merged = mergeAfterConflict(base, mine, theirs, new Map([['b', 'theirs' as const]]));
    expect(merged).toEqual([
      flowScreen('a', 'A mine'),
      flowScreen('b', 'B theirs'),
      flowScreen('c', 'C theirs'),
    ]);
  });

  it('keeps their new blocks after the closest surviving neighbour and honours removals', () => {
    const mine = [flowScreen('a', 'A'), flowScreen('n', 'my new')];
    const theirs = [
      flowScreen('a', 'A'),
      flowScreen('x', 'their new'),
      flowScreen('b', 'B'),
      flowScreen('c', 'C'),
    ];
    const merged = mergeAfterConflict(base, mine, theirs, new Map());
    expect(merged.map((block) => block.id)).toEqual(['a', 'x', 'n']);
  });

  it('keeps their edit of a block I removed unless I chose my removal', () => {
    const mine = [flowScreen('a', 'A'), flowScreen('c', 'C')];
    const theirs = [flowScreen('a', 'A'), flowScreen('b', 'B edited'), flowScreen('c', 'C')];
    expect(mergeAfterConflict(base, mine, theirs, new Map()).map((block) => block.id)).toEqual([
      'a',
      'b',
      'c',
    ]);
    expect(
      mergeAfterConflict(base, mine, theirs, new Map([['b', 'mine' as const]])).map((b) => b.id),
    ).toEqual(['a', 'c']);
  });
});

describe('buildDiffRows', () => {
  it('marks changes and shows removed blocks where they were', () => {
    const from = [flowScreen('a', 'A'), flowScreen('b', 'B'), flowScreen('c', 'C')];
    const to = [flowScreen('a', 'A2'), flowScreen('c', 'C'), flowScreen('d', 'D')];
    const rows = buildDiffRows(from, to, {
      from: 1,
      to: 2,
      unified: '',
      changes: [
        { blockId: 'a', change: 'modified', before: from[0] ?? null, after: to[0] ?? null },
        { blockId: 'b', change: 'removed', before: from[1] ?? null, after: null },
        { blockId: 'd', change: 'added', before: null, after: to[2] ?? null },
      ],
    });
    expect(rows.map((row) => [row.block.id, row.marker])).toEqual([
      ['a', 'modified'],
      ['b', 'removed'],
      ['c', null],
      ['d', 'added'],
    ]);
  });
});

describe('buildPathTree', () => {
  it('shows a path without a document as a folder named by its segment, at any depth', () => {
    const [folder] = buildPathTree([summary({ id: 'f', path: '기획/화면/메모', title: '메모 화면 흐름' })]);
    const inner = folder?.children[0];

    expect([folder?.name, folder?.path, folder?.document]).toEqual(['기획', '기획', null]);
    expect([inner?.name, inner?.path, inner?.document]).toEqual(['화면', '기획/화면', null]);
    expect(inner?.children.map((node) => node.document?.id)).toEqual(['f']);
  });

  it('groups documents into folders by path segment, folders first', () => {
    const tree = buildPathTree([
      summary({ id: '1', path: 'readme' }),
      summary({ id: '2', path: 'guides/setup' }),
      summary({ id: '3', path: 'guides/deploy' }),
    ]);
    expect(tree.map((node) => node.name)).toEqual(['guides', 'readme']);
    expect(tree[0]?.children.map((node) => [node.name, node.document?.id])).toEqual([
      ['deploy', '3'],
      ['setup', '2'],
    ]);
  });
});

describe('document hierarchy', () => {
  const documents = [
    summary({ id: 'g', path: 'guides', title: '가이드' }),
    summary({ id: 's', path: 'guides/setup', title: '설치' }),
    summary({ id: 'd', path: 'guides/deploy', title: '배포' }),
    summary({ id: 'c', path: 'guides/deploy/ci', title: 'CI' }),
    summary({ id: 'o', path: 'guides-old/notes', title: '옛 메모' }),
  ];

  it('counts every document under a path but not one whose name only starts the same', () => {
    expect(descendantCount(documents, 'guides')).toBe(3);
    expect(descendantCount(documents, 'guides/deploy/ci')).toBe(0);
  });

  it('names the documents above a path by title, and a missing one by its segment', () => {
    expect(breadcrumbOf(documents, 'guides/deploy/ci')).toEqual([
      { path: 'guides', title: '가이드', id: 'g' },
      { path: 'guides/deploy', title: '배포', id: 'd' },
    ]);
    expect(breadcrumbOf(documents, 'guides-old/notes')).toEqual([
      { path: 'guides-old', title: 'guides-old', id: null },
    ]);
    expect(breadcrumbOf(documents, 'guides')).toEqual([]);
  });

  it('finds the documents that went to the trash together with one, not those trashed on their own', () => {
    const at = '2026-10-30T00:00:00Z';
    const plans = { ...summary({ id: 'p', path: 'plans' }), trashedAt: at };
    const trash = [
      plans,
      { ...summary({ id: 'q', path: 'plans/q4' }), trashedAt: at },
      { ...summary({ id: 'r', path: 'plans/old' }), trashedAt: '2026-10-01T00:00:00Z' },
      { ...summary({ id: 'x', path: 'plans-x' }), trashedAt: at },
    ];

    expect(trashedTogether(trash, plans).map((document) => document.id)).toEqual(['q']);
  });

  it('treats a document and everything under it as one place to keep a move out of', () => {
    expect(isWithinPath('guides', 'guides')).toBe(true);
    expect(isWithinPath('guides/deploy/ci', 'guides')).toBe(true);
    expect(isWithinPath('guides-old', 'guides')).toBe(false);
    expect(isWithinPath('guides', 'guides/deploy')).toBe(false);
  });
});

describe('document inputs', () => {
  it('accepts 1..10 segments of letters, digits and . _ - only', () => {
    expect(isValidPath('설계/api_v2.1-draft')).toBe(true);
    expect(isValidPath(Array.from({ length: 10 }, () => 'a').join('/'))).toBe(true);
    expect(isValidPath(Array.from({ length: 11 }, () => 'a').join('/'))).toBe(false);
    expect(isValidPath('my doc')).toBe(false);
    expect(isValidPath('/guides')).toBe(false);
    expect(isValidPath('a'.repeat(81))).toBe(false);
    expect(isValidPath(Array.from({ length: 4 }, () => 'a'.repeat(80)).join('/'))).toBe(false);
  });

  it('moves a document into a folder or the space root keeping its own name', () => {
    expect(movedPath('guides/setup', 'design/api')).toBe('design/api/setup');
    expect(movedPath('guides/setup', '')).toBe('setup');
  });

  it('normalizes paths and tags', () => {
    expect(normalizePath(' /guides// setup / ')).toBe('guides/setup');
    expect(parseTags('a, b,,a , c')).toEqual(['a', 'b', 'c']);
  });
});

describe('isFolderOpen', () => {
  it('opens only the folders around the open document until someone toggles one', () => {
    const none = new Map<string, boolean>();

    expect(isFolderOpen('guides', 'guides/deploy/ci', none)).toBe(true);
    expect(isFolderOpen('guides/deploy', 'guides/deploy/ci', none)).toBe(true);
    expect(isFolderOpen('guides', 'guides', none)).toBe(true);
    expect(isFolderOpen('guide', 'guides/deploy/ci', none)).toBe(false);
    expect(isFolderOpen('design', 'guides/deploy/ci', none)).toBe(false);
    expect(isFolderOpen('design', null, none)).toBe(false);
  });

  it('follows the reader once they open or close a folder', () => {
    const toggled = new Map([
      ['guides', false],
      ['design', true],
    ]);

    expect(isFolderOpen('guides', 'guides/setup', toggled)).toBe(false);
    expect(isFolderOpen('design', 'guides/setup', toggled)).toBe(true);
  });
});
