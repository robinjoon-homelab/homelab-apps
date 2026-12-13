import { expect, it } from 'vitest';
import type { DesignObject, FlowDesignBlock } from '../../../../../../domain/document/designBlock';
import { editDesignTheme } from '../../../../../../domain/flow/editDesignTheme';
import { resolveThemedScene } from './resolveThemedScene';

const homelab = { systemId: 'homelab', version: '0.3.0' };
const minimal = { systemId: 'minimal', version: '0.2.0' };
const block = (id: string, design: DesignObject): FlowDesignBlock => ({
  type: 'flowDesign',
  id,
  design: { id, ...design },
});
const token = (id: string, value: string, dark: string) => ({
  id,
  type: 'color',
  value,
  modes: [{ mode: 'hl-dark', value: dark }],
});
const blocks = [
  block('settings', { kind: 'settings', modelVersion: 4 }),
  block('tokens', {
    kind: 'tokens',
    entries: [token('hl-action', '#006358', '#76dfc7'), token('wire-ink', '#222222', '#eeeeee')],
  }),
  block('wire:text', {
    kind: 'component',
    props: [
      { id: 'value', type: 'text' },
      { id: 'role', type: 'choice', initial: 'body', choices: [{ id: 'body' }, { id: 'action' }] },
    ],
    root: {
      id: 'message',
      kind: 'text',
      text: { prop: 'value' },
      style: { text: { size: 17, color: { token: 'wire-ink' } } },
    },
    variants: [
      {
        when: { prop: 'role', choice: 'action' },
        target: { owner: 'wire:text', node: 'message' },
        set: { style: { text: { color: { token: 'hl-action' } } } },
      },
    ],
  }),
  ...['hl-light', 'hl-dark'].map((themeMode) =>
    block(themeMode, {
      kind: 'screen',
      themeMode,
      root: {
        id: 'canvas',
        kind: 'box',
        children: [
          { kind: 'instance', id: 'note', component: 'wire:text', inputs: { value: '안내' } },
          {
            kind: 'instance',
            id: 'cta',
            component: 'wire:text',
            inputs: { value: '다시 시도', role: 'action' },
          },
        ],
      },
    }),
  ),
];

it.each([
  ['hl-light', '#222222', '#006358', '#2445df'],
  ['hl-dark', '#eeeeee', '#76dfc7', '#9cb4ff'],
])(
  '수정한 wire:text의 역할과 전용 색을 유지하고 %s 화면의 공통 색과 테마 해제를 반영한다',
  (screen, ink, green, blue) => {
    const first = editDesignTheme(blocks, homelab);
    const second = editDesignTheme(first, minimal);
    const restored = editDesignTheme(second);
    const scene = resolveThemedScene(second, screen);
    expect(scene.root?.children.map(({ node }) => node)).toMatchObject([
      { id: 'message', text: '안내', style: { text: { size: 17, color: ink } } },
      { id: 'message', text: '다시 시도', style: { text: { size: 17, color: blue } } },
    ]);
    expect(resolveThemedScene(first, screen).root?.children[1]?.node.style).toMatchObject({
      text: { color: green },
    });
    expect(restored).toEqual(blocks);
    expect(resolveThemedScene(restored, screen)).toEqual(resolveThemedScene(blocks, screen));
  },
);
