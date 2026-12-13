import { expect, it } from 'vitest';
import homelab from '../../../../../../platform/design-systems/homelab/0.2.0/tokens.json';
import minimal from '../../../../../../platform/design-systems/minimal/0.2.0/tokens.json';
import type { DesignObject, FlowDesignBlock } from '../document/designBlock';
import { resolveDesignScene, type DesignOccurrence } from './designScene';
import { editDesignTheme } from './editDesignTheme';
import { asText } from './designValue';
import templates from './wireComponentTemplates.json';

const selection = { systemId: 'minimal', version: '0.2.0' };
const theme = { tokens: minimal, originals: [homelab] };
const block = (design: DesignObject): FlowDesignBlock => ({
  type: 'flowDesign',
  id: 'stored-' + (asText(design.id) ?? ''),
  design,
});
const template = (kind: keyof typeof templates) => templates[kind] as DesignObject;
const settings = block({ kind: 'settings', id: 'settings', modelVersion: 4, theme: selection });
const position = { mode: 'absolute', x: { start: 22 }, y: { start: 55 } };
const size = { x: { mode: 'fixed', px: 300 }, y: { mode: 'fixed', px: 66 } };
const instance = (kind: string, inputs: DesignObject = {}): DesignObject => ({
  kind: 'instance',
  id: kind,
  component: 'wire:' + kind,
  position,
  size,
  inputs: { label: '제목', value: '그대로', ...inputs },
});
const screen = (children: DesignObject[], themeMode = 'hl-light') =>
  block({ kind: 'screen', id: 'screen', themeMode, root: { id: 'root', kind: 'box', children } });
function layers(layer?: DesignOccurrence | null): DesignOccurrence[] {
  return layer ? [layer, ...layer.children.flatMap(layers)] : [];
}

const looks: [keyof typeof templates, string, string, DesignObject][] = [
  ['title', 'large', 'caption', { text: { size: 22, color: '#10182d' } }],
  ['title', 'small', 'caption', { text: { size: 15, color: '#10182d' } }],
  ['text', '', 'caption', { text: { size: 12, color: '#4b5670' } }],
  ['field', 'normal', 'input', { fill: '#ffffff', border: { top: { color: '#707d9b' } } }],
  ['field', 'inactive', 'input', { fill: '#f4f6fb' }],
  ['select', 'normal', 'input', { fill: '#ffffff', radius: { topLeft: 2 } }],
  ['select', 'inactive', 'caption', { text: { color: '#4b5670' } }],
  ['area', 'normal', 'caption', { text: { color: '#10182d', lineHeight: { multiple: 1.5 } } }],
  ['area', 'inactive', 'input', { fill: '#f4f6fb' }],
  ['button', 'primary', 'body', { fill: '#2445df', radius: { topLeft: 2 } }],
  ['button', 'secondary', 'caption', { text: { color: '#10182d' } }],
  ['button', 'disabled', 'body', { fill: '#f4f6fb' }],
  ['link', '', 'caption', { text: { color: '#2445df', underline: true } }],
  ['list', '', 'row', { border: { top: { color: '#dbe0ec' } } }],
  ['option', '', 'caption', { text: { color: '#4b5670' } }],
  ['notice', 'info', 'body', { fill: '#eaf0ff', radius: { topLeft: 2 } }],
  ['notice', 'error', 'body', { fill: '#fff0f4' }],
  ['notice', 'ok', 'caption', { text: { color: '#086451' } }],
  ['path', '', 'body', { fill: '#f4f6fb', radius: { topLeft: 2 } }],
  ['path', '', 'date', { text: { size: 11.5, color: '#10182d' } }],
  ['bar', '', 'body', { border: { bottom: { color: '#dbe0ec' } } }],
  ['crumb', '', 'caption', { text: { color: '#4b5670' } }],
  ['block', '', 'caption', { text: { color: '#10182d' } }],
  ['box', 'white', 'body', { fill: '#ffffff', radius: { topLeft: 4 } }],
  ['box', 'sheet', 'body', { fill: '#ffffff', radius: { topLeft: 18, bottomLeft: 0 } }],
  ['box', 'gray', 'body', { fill: '#f4f6fb', radius: { topLeft: 2 } }],
  ['box', 'dim', 'body', { fill: '#10182d6b', radius: { topLeft: 0 } }],
  [
    'box',
    'outline',
    'body',
    { fill: '#00000000', border: { top: { color: '#707d9b', line: 'dashed', width: 1.5 } } },
  ],
  ['box', 'handle', 'body', { fill: '#707d9b', radius: { topLeft: 2 } }],
  ['image', '', 'placeholder', { fill: '#f4f6fb' }],
];

it.each(looks)(
  '기본 부품 %s %s의 모양과 내용, 주소를 유지하면서 역할에 맞는 색을 표시한다',
  (kind, look, id, expected) => {
    const input = {
      ...(look ? { look } : {}),
      ...(kind === 'list' ? { items: [{ itemKey: 'one', fields: { text: '첫 행' } }] } : {}),
      ...(kind === 'path' ? { dateLayout: 'dated', date: '2026-12-13' } : {}),
    };
    const blocks = [settings, block(template(kind)), screen([instance(kind, input)])];
    const before = JSON.stringify(blocks);
    const original = editDesignTheme(blocks);
    const base = resolveDesignScene(original, 'screen');
    expect(resolveDesignScene(original, 'screen', undefined, theme)).toEqual(base);
    const themed = resolveDesignScene(blocks, 'screen', undefined, theme);
    expect(themed.warnings).toEqual([]);
    expect(themed.inputs).toEqual(base.inputs);
    const nodes = layers(themed.root);
    expect(nodes.find((l) => l.address.node === id)?.node.style).toMatchObject(expected);
    const content = ({ address, mounts, node }: DesignOccurrence) => ({
      address,
      mounts,
      text: node.text,
      visible: node.visible,
      icon: node.icon,
      size: node.size,
      position: node.position,
    });
    expect(nodes.map(content)).toEqual(layers(base.root).map(content));
    expect(JSON.stringify(blocks)).toEqual(before);
  },
);

it('상태의 글자·색·크기, 인스턴스 덮어쓰기와 이미지 슬롯을 우선하고 다른 부품은 화면 모드를 따른다', () => {
  const photo = {
    id: 'photo',
    kind: 'image',
    asset: 'asset-id',
    alt: '그림',
    fit: 'contain',
    style: { radius: { topLeft: 8 } },
  };
  const caption = { owner: 'wire:button', node: 'caption' };
  const button = {
    ...instance('button'),
    overrides: [{ op: 'set', target: caption, fields: { style: { text: { size: 17 } } } }],
  };
  const via = [{ owner: 'screen', instance: 'button', component: 'wire:button' }];
  const blocks = [
    settings,
    block(template('button')),
    block(template('image')),
    block(template('notice')),
    screen(
      [
        button,
        { ...instance('image'), slots: { picture: [photo] } },
        { ...instance('notice'), themeMode: 'light' },
      ],
      'hl-dark',
    ),
    block({
      kind: 'state',
      id: 'busy',
      screen: 'screen',
      changes: [
        { op: 'input', target: { owner: 'screen', node: 'button' }, prop: 'look', value: 'disabled' },
        { op: 'input', target: { owner: 'screen', node: 'button' }, prop: 'value', value: '진행 중' },
        {
          op: 'set',
          target: { ...caption, via },
          fields: { style: { text: { color: '#1f1f1d', size: 19 } } },
        },
      ],
    }),
  ];
  const base = resolveDesignScene(blocks, 'screen', undefined, theme);
  const busy = resolveDesignScene(blocks, 'screen', 'busy', theme);
  expect(base.root?.children[0]?.node).toMatchObject({ position, size, style: { fill: '#9cb4ff' } });
  expect(base.root?.children[0]?.children[0]?.node).toMatchObject({
    text: '그대로',
    style: { text: { color: '#081434', size: 17 } },
  });
  expect(busy.root?.children[0]?.node.style).toMatchObject({ fill: '#171e30' });
  expect(busy.root?.children[0]?.children[0]?.node).toMatchObject({
    text: '진행 중',
    style: { text: { color: '#1f1f1d', size: 19 } },
  });
  expect(busy.root?.children[1]?.children[0]?.node).toEqual(photo);
  expect(busy.root?.children[2]?.node.style).toMatchObject({ fill: '#eaf0ff' });
  expect(busy.warnings).toEqual([]);
});

it.each(['hl-light', 'hl-dark', 'light', 'dark'])(
  '수정한 원본과 문서 전용 토큰을 유지하고 공통 색만 %s 모드로 바꾼다',
  (mode) => {
    const entries: (DesignObject & { id: string })[] = [
      {
        id: 'hl-action',
        type: 'color',
        name: '동작과 선택',
        value: '#006358',
        modes: [{ mode: 'hl-dark', value: '#76dfc7' }],
      },
      { id: 'hl-ink', type: 'color', value: '#abcdef' },
      { id: 'hl-muted', type: 'color', value: '#586564', modes: [{ mode: 'hl-dark', value: '#112233' }] },
      { id: 'wire-ink', type: 'color', value: '#192424' },
      { id: 'alias', type: 'color', value: { token: 'hl-action' } },
    ];
    const custom = { ...template('button'), name: '내 버튼' };
    const blocks = [
      settings,
      block(custom),
      block({ kind: 'tokens', id: 'tokens', entries }),
      screen(
        [
          instance('button'),
          ...entries.map(({ id }) => ({ kind: 'box', id, style: { fill: { token: id } } })),
        ],
        mode,
      ),
    ];
    const scene = resolveDesignScene(blocks, 'screen', undefined, theme);
    const action = mode.endsWith('dark') ? '#9cb4ff' : '#2445df';
    expect(scene.root?.children[0]).toEqual(resolveDesignScene(blocks, 'screen').root?.children[0]);
    expect(scene.root?.children.slice(1).map((l) => l.node.style)).toEqual(
      [action, '#abcdef', mode === 'hl-dark' ? '#112233' : '#586564', '#192424', action].map((fill) => ({
        fill,
      })),
    );
    expect(scene.warnings).toEqual([]);
  },
);

it('문서 토큰의 이름과 직접 지정한 색·반경은 기본 버튼의 테마 역할과 겹쳐도 덮어쓰지 않는다', () => {
  const direct = {
    ...instance('button'),
    id: 'direct',
    style: { fill: '#1f1f1d', radius: { topLeft: 8 } },
  };
  const blocks = [
    settings,
    block(template('button')),
    block({ kind: 'tokens', id: 'tokens', entries: [{ id: 'action', type: 'color', value: '#222222' }] }),
    screen([instance('button'), direct, { kind: 'box', id: 'custom', style: { fill: { token: 'action' } } }]),
  ];
  const scene = resolveDesignScene(blocks, 'screen', undefined, theme);
  expect(scene.root?.children.map((layer) => layer.node.style)).toMatchObject([
    { fill: '#2445df', radius: { topLeft: 2 } },
    { fill: '#1f1f1d', radius: { topLeft: 8, topRight: 2 } },
    { fill: '#222222' },
  ]);
});

it('상태에서 어두운 루트에 삽입한 제목은 루트의 모드를 따르고 테마 없는 문서는 기존 해석을 유지한다', () => {
  const blocks = [
    settings,
    block(template('title')),
    block({
      id: 'screen',
      kind: 'screen',
      root: { kind: 'box', id: 'root', themeMode: 'hl-dark', children: [] },
    }),
    block({
      id: 'added',
      kind: 'state',
      screen: 'screen',
      changes: [
        {
          op: 'insert',
          at: { parent: { owner: 'screen', node: 'root' }, edge: 'last' },
          node: instance('title'),
        },
      ],
    }),
  ];
  const title = (doc: readonly FlowDesignBlock[]) =>
    resolveDesignScene(doc, 'screen', 'added', theme).root?.children[0]?.children[0];
  expect(title(blocks)?.node.style).toMatchObject({ text: { color: '#f1f5ff' } });
  expect(title(blocks)?.address.via).toEqual([
    { owner: 'added', instance: 'title', component: 'wire:title' },
  ]);
  expect(title(editDesignTheme(blocks))?.node.style).toMatchObject({ text: { color: '#1f1f1d' } });
});

it('삽입 뒤 부모를 옮겨도 자손의 기본 색과 인스턴스 토큰을 최종 위치에서 읽고 명시한 모드는 유지한다', () => {
  const surface = { fill: { token: 'hl-action' } };
  const panel = { owner: 'screen', node: 'panel' };
  const blocks = [
    settings,
    block(template('button')),
    block(template('title')),
    block({
      id: 'tokens',
      kind: 'tokens',
      entries: [
        { id: 'hl-action', type: 'color', value: '#006358', modes: [{ mode: 'hl-dark', value: '#76dfc7' }] },
      ],
    }),
    screen([
      { kind: 'box', id: 'night', themeMode: 'hl-dark', children: [] },
      {
        kind: 'box',
        id: 'panel',
        style: surface,
        children: [
          { ...instance('button'), style: surface },
          { ...instance('title'), id: 'light', themeMode: 'hl-light' },
        ],
      },
    ]),
    block({
      id: 'moved',
      kind: 'state',
      screen: 'screen',
      changes: [
        { op: 'insert', at: { parent: panel, edge: 'last' }, node: instance('title') },
        { op: 'move', target: panel, at: { parent: { owner: 'screen', node: 'night' }, edge: 'last' } },
      ],
    }),
  ];
  const scene = resolveDesignScene(blocks, 'screen', 'moved', theme);
  const moved = scene.root?.children[0]?.children[0];
  expect(scene.warnings).toEqual([]);
  expect(moved?.node.style).toMatchObject({ fill: '#9cb4ff' });
  expect(moved?.children[0]?.node.style).toMatchObject({ fill: '#9cb4ff' });
  expect(moved?.children.map((l) => l.children[0]?.node.style)).toMatchObject([
    { text: { color: '#081434' } },
    { text: { color: '#10182d' } },
    { text: { color: '#f1f5ff' } },
  ]);
  const legacy = resolveDesignScene(editDesignTheme(blocks), 'screen', 'moved', theme);
  expect(legacy.root?.children[0]?.children[0]?.node.style).toEqual({ fill: '#006358' });
});

it('기본 모서리 반경 토큰이 0이면 직각으로 표시하고 손잡이의 고유 모양은 유지한다', () => {
  const square = { ...theme, tokens: { ...minimal, radius: { control: 0, group: 0 } } };
  const children = ['white', 'gray', 'handle'].map((look) => ({ ...instance('box', { look }), id: look }));
  const doc = [settings, block(template('box')), screen(children)];
  const scene = resolveDesignScene(doc, 'screen', undefined, square);
  expect(scene.root?.children.map((child) => child.node.style)).toMatchObject([
    { radius: { topLeft: 0 } },
    { radius: { topLeft: 0 } },
    { radius: { topLeft: 2 } },
  ]);
});
