import { describe, expect, it } from 'vitest';
import type { Block } from '../document/block';
import type { DesignJson, DesignObject } from '../document/designBlock';
import { isDesignObject } from '../document/designBlock';
import { describeBlock } from './blockHistory';
import type { FlowDesignBlock } from '../document/designBlock';
import { sizeAxisChanges } from './editCanvasGeometry';
import { editDesignNode, editDesignPrecision, findDesignNode } from './editDesign';
import { newElement } from './flow';
import { historyNames } from './historyNames';

function design(id: string, fields: DesignObject): Block {
  return { id, type: 'flowDesign', design: { id, ...fields } };
}

function text(id: string, name: string, value: DesignJson, fields: DesignObject = {}): DesignObject {
  return { id, kind: 'text', name, text: value, ...fields };
}

function box(id: string, name: string, children: readonly DesignObject[]): DesignObject {
  return { id, kind: 'box', name, layout: { mode: 'free' }, children };
}

function screen(children: readonly DesignObject[], fields: DesignObject = {}): Block {
  return design('login', {
    kind: 'screen',
    code: 'L-01',
    name: '로그인',
    ...fields,
    root: box('canvas', '화면', children),
  });
}

function state(changes: readonly DesignObject[]): Block {
  return design('failed', { kind: 'state', screen: 'login', name: '실패', changes });
}

const button = design('button', {
  kind: 'component',
  name: '버튼',
  props: [{ id: 'p1', name: '표시할 글자', type: 'text' }],
  root: box('body', '몸통', [text('caption', '글자', { prop: 'p1' })]),
});

function detail(before: Block | null, after: Block | null, others: readonly Block[] = []) {
  const block = after ?? before;
  if (block === null) throw new Error('a row needs a block');
  const marker = before === null ? 'added' : after === null ? 'removed' : 'modified';
  return describeBlock(
    { block, marker, before },
    historyNames(before === null ? others : [...others, before]),
    historyNames(after === null ? others : [...others, after]),
  );
}

/** Each change as one line, in the order the page shows them. */
function lines(before: Block, after: Block, others: readonly Block[] = []): string[] {
  return detail(before, after, others).changes.map(
    (change) =>
      `${[change.layer, change.field].filter(Boolean).join(' / ')}: ${change.before} → ${change.after}`,
  );
}

describe('the title', () => {
  it('names the kind of every block format, with the code of the screen it belongs to', () => {
    const settings = { id: 'settings01', type: 'flowSettings', frame: 'phone', idPrefix: 'M', nextScreen: 2 };
    const legacyScreen = {
      id: 'screen0001',
      type: 'flowScreen',
      screenId: 'M-01',
      name: '메모',
      entry: '',
      frame: null,
      frameW: null,
      frameH: null,
      desc: '',
    };
    const blocks = [
      settings,
      legacyScreen,
      { ...newElement('element001', 'button', 390, 844), label: '저장' },
      design('s', { kind: 'settings' }),
      design('t', { kind: 'tokens', entries: [] }),
      button,
      screen([]),
      state([]),
      design('a', { kind: 'annotation', screen: 'login', name: '안내', target: {} }),
    ] as Block[];
    const names = historyNames(blocks);

    expect(
      blocks.map((block) => {
        const { kind, code, name, facts, changes, sources } = describeBlock(
          { block, marker: null, before: null },
          names,
          names,
        );
        expect([facts, changes, sources]).toEqual([[], [], []]);
        return [kind, code, name].filter(Boolean).join(' ');
      }),
    ).toEqual([
      '구형 설정',
      '구형 화면 M-01 메모',
      '구형 요소 M-01 저장',
      '설정',
      '토큰',
      '공통 부품 버튼',
      '화면 L-01 로그인',
      '상태 L-01 실패',
      '주석 L-01 안내',
    ]);
  });
});

describe('an added or removed block', () => {
  it('says what a person reads on a screen and how many layers it holds', () => {
    const added = screen([box('card', '카드', [text('guide', '안내', '로그인하세요.')])], {
      entry: '첫 화면',
      description: '초대받은 사람만 들어온다.',
      frame: 'phone',
    });
    const facts = [
      { label: '진입 경로', value: '첫 화면' },
      { label: '설명', value: '초대받은 사람만 들어온다.' },
      { label: '기기 틀', value: '휴대폰' },
      { label: '레이어', value: '3개' },
    ];
    expect(detail(null, added)).toMatchObject({ facts, changes: [], sources: [] });
    expect(detail(added, null)).toMatchObject({ facts, changes: [], sources: [] });
  });

  it('names the screen, layer and destination of an annotation instead of their ids', () => {
    const annotation = design('note', {
      kind: 'annotation',
      screen: 'login',
      name: '계속하기',
      description: '',
      target: { owner: 'login', node: 'go' },
      actions: [{ when: '누르면', to: { screen: 'login' }, mode: 'page' }],
    });
    expect(detail(annotation, null, [screen([text('go', '계속 버튼', '계속')])]).facts).toEqual([
      { label: '화면', value: 'L-01 로그인' },
      { label: '대상 레이어', value: '계속 버튼' },
      { label: '이동', value: '조건: 누르면, 이동할 곳: (화면: L-01 로그인), 방식: 페이지 이동' },
    ]);
  });
});

describe('a changed block', () => {
  it('lists changed fields of the block and of the layer they belong to', () => {
    expect(
      lines(
        screen([text('guide', '안내', '로그인하세요.', { size: { x: { mode: 'fixed', px: 354 } } })]),
        screen([text('guide', '안내', '초대받은 계정으로.', { size: { x: { mode: 'fill' } } })], {
          description: '새 설명',
          frame: 'desktop',
        }),
      ),
    ).toEqual([
      '설명: 없음 → 새 설명',
      '기기 틀: 문서 기본값 → 데스크톱',
      '안내 / 문구: 로그인하세요. → 초대받은 계정으로.',
      '안내 / 크기 · 가로: 고정 354px → 영역 채우기',
    ]);
  });

  it('keeps the stored name of a field it has no word for', () => {
    expect(
      lines(
        screen([text('guide', '안내', '글', { futureField: 1 })]),
        screen([text('guide', '안내', '글', { futureField: 2 })]),
      ),
    ).toEqual(['안내 / futureField: 1 → 2']);
  });

  it('reports an added, removed, moved and reordered layer once each', () => {
    const before = screen([
      box('old', '예전 카드', [text('old-text', '예전 글', '글')]),
      box('card', '카드', [text('moved', '옮긴 글', '글')]),
      text('last', '끝', '글'),
    ]);
    const after = screen([
      text('moved', '옮긴 글', '글'),
      text('last', '끝', '글'),
      box('card', '카드', []),
      box('new', '새 카드', [text('a', '가', '글'), box('b', '나', [text('c', '다', '글')])]),
    ]);
    expect(lines(before, after)).toEqual([
      '옮긴 글 / 상위 레이어: 카드 → 화면',
      '새 카드 / 레이어: 없음 → 상자 · 하위 레이어 3개',
      '예전 카드 / 레이어: 상자 · 하위 레이어 1개 → 없음',
      '화면 / 하위 레이어 순서: 카드, 끝 → 끝, 카드',
    ]);
  });

  it('adds the id to a layer name that another layer shares', () => {
    expect(
      lines(
        screen([text('one', '글', '가'), text('two', '글', '나')]),
        screen([text('one', '글', '가'), text('two', '글', '다')]),
      ),
    ).toEqual(['글 (two) / 문구: 나 → 다']);
  });

  it('names what a state changes on its screen', () => {
    const target = { owner: 'login', node: 'guide' };
    const at = { parent: { owner: 'login', node: 'canvas' }, edge: 'last' };
    expect(
      lines(
        state([
          { op: 'leaf', target, path: 'text', value: '다시 시도하세요.' },
          { op: 'hide', target },
        ]),
        state([
          { op: 'leaf', target, path: 'text', value: '비밀번호를 확인하세요.' },
          { op: 'insert', at, node: text('alert', '경고', '실패') },
        ]),
        [screen([text('guide', '안내', '로그인하세요.')])],
      ),
    ).toEqual([
      '경고 / 레이어: 없음 → 텍스트 · 실패',
      '안내 / 문구: 다시 시도하세요. → 비밀번호를 확인하세요.',
      '안내 / 표시: 아니요 → 화면과 같음',
      '경고 / 넣은 위치: 없음 → 상위 레이어: 화면, 자리: 맨 뒤',
    ]);
  });

  it('names the inputs and the inner layers an instance changes', () => {
    const instance = (label: string, overrides: readonly DesignObject[]) =>
      screen([
        { id: 'go', kind: 'instance', name: '계속', component: 'button', inputs: { p1: label }, overrides },
      ]);
    const target = { owner: 'button', node: 'caption' };
    expect(
      lines(instance('계속', []), instance('계속하기', [{ op: 'set', target, fields: { visible: false } }]), [
        button,
      ]),
    ).toEqual(['계속 / 입력값 · 표시할 글자: 계속 → 계속하기', '계속 › 글자 / 표시: 원본과 같음 → 아니요']);
  });

  it('follows tokens by id and list entries without an id by position', () => {
    const tokens = (entries: readonly DesignObject[]) => design('tokens', { kind: 'tokens', entries });
    expect(
      lines(
        tokens([
          { id: 'ink', name: '본문', type: 'color', value: '#000' },
          { id: 'old', name: '예전', type: 'color', value: '#111' },
        ]),
        tokens([{ id: 'ink', name: '본문', type: 'color', value: '#222' }]),
      ),
    ).toEqual(['토큰 본문 · 값: #000 → #222', '토큰 예전: 이름: 예전, 유형: color, 값: #111 → 없음']);

    const actions = (...to: readonly string[]) =>
      design('note', {
        kind: 'annotation',
        screen: 'login',
        name: '계속',
        target: {},
        actions: to.map((when) => ({ when, mode: 'same' })),
      });
    expect(lines(actions('누르면', '길게 누르면'), actions('밀면', '누르면', '길게 누르면'))).toEqual([
      '이동 1: 없음 → 조건: 밀면, 방식: 같은 화면',
    ]);
  });

  it('compares a legacy element by the words of its editor', () => {
    const before = { ...newElement('element001', 'button', 390, 844), label: '저장' };
    expect(
      lines(before, {
        ...before,
        kind: 'link',
        x: before.x + 8,
        pinned: true,
        actions: [{ when: '누르면', to: 'M-02', mode: 'page' }],
      }),
    ).toEqual([
      '종류: 버튼 → 링크',
      `가로 위치: ${before.x} → ${before.x + 8}`,
      '위치 잠금: 아니요 → 예',
      '누르면 1: 없음 → 조건: 누르면, 이동할 곳: M-02, 방식: 페이지 이동',
    ]);
  });

  it('tells apart two values that read the same', () => {
    const annotation = (node: string) =>
      design('note', { kind: 'annotation', screen: 'login', name: '글', target: { owner: 'login', node } });
    const [line] = lines(annotation('one'), annotation('two'), [
      screen([text('one', '글', '가'), text('two', '글', '나')]),
    ]);
    expect(line).toBe('대상 레이어: {"owner":"login","node":"one"} → {"owner":"login","node":"two"}');
  });
});

/** Histories made by the functions of the web editor, which join an edit only with the one right before it. */
describe('edits a state or an instance makes more than once', () => {
  const blocks = [
    button,
    screen([
      text('guide', '안내', '로그인하세요.', {
        size: { x: { mode: 'fixed', px: 300 }, y: { mode: 'hug' } },
        position: { mode: 'absolute', x: { start: 40 }, y: { start: 8 } },
        style: { fills: [{ id: 'f1', kind: 'solid', color: '#fff' }] },
      }),
      text('note', '도움말', { runs: [{ id: 'r1', text: '굵게' }] }),
      { id: 'go', kind: 'instance', name: '계속', component: 'button', inputs: { p1: '계속' } },
    ]),
    state([]),
  ] as FlowDesignBlock[];
  const scope = { screen: 'login', state: 'failed' };
  const guide = { owner: 'login', node: 'guide' };
  const note = { owner: 'login', node: 'note' };
  type Edit = (blocks: readonly FlowDesignBlock[]) => FlowDesignBlock[];
  const write =
    (target: typeof guide, value: string): Edit =>
    (now) =>
      editDesignNode(now, scope, target, { kind: 'leaf', path: 'text', value });
  const clear =
    (path: string): Edit =>
    (now) =>
      editDesignNode(now, scope, guide, { kind: 'mask', path });
  const paint = (edit: Parameters<typeof editDesignPrecision>[3]): Edit => {
    return (now) => editDesignPrecision(now, scope, guide, edit);
  };
  const edited = (edits: readonly Edit[]) =>
    edits.reduce<readonly FlowDesignBlock[]>((now, edit) => edit(now), blocks);
  function between(id: string, earlier: readonly Edit[], later: readonly Edit[]): string[] {
    const [was, now] = [edited(earlier), edited([...earlier, ...later])];
    const [before, after] = [was, now].map((side) => side.find((block) => block.id === id));
    if (before === undefined || after === undefined) throw new Error(`no block ${id}`);
    expect(after).not.toEqual(before);
    return lines(before, after, now);
  }

  it('compares the last value of each side when other edits lie in between', () => {
    expect(
      between('failed', [write(guide, '첫 문구'), write(note, '다른 글')], [write(guide, '둘째 문구')]),
    ).toEqual(['안내 / 문구: 첫 문구 → 둘째 문구']);
  });

  it('lets a cleared value and a new value replace each other', () => {
    expect(between('failed', [write(guide, '첫 문구'), write(note, '다른 글')], [clear('text')])).toEqual([
      '안내 / 문구: 첫 문구 → 값 지움',
    ]);
    expect(between('failed', [clear('text'), write(note, '다른 글')], [write(guide, '둘째 문구')])).toEqual([
      '안내 / 문구: 값 지움 → 둘째 문구',
    ]);
  });

  it('lists nothing when a later edit leaves the value as it was', () => {
    expect(
      between('failed', [write(guide, '첫 문구'), write(note, '다른 글')], [write(guide, '첫 문구')]),
    ).toEqual([]);
  });

  it('applies an inner edit to the whole value set before it', () => {
    const size: Edit = (now) =>
      editDesignNode(now, scope, guide, {
        kind: 'leaf',
        path: 'size',
        value: { x: { mode: 'fixed', px: 100 }, y: { mode: 'hug' } },
      });
    const width: Edit = (now) =>
      editDesignNode(now, scope, guide, { kind: 'leaf', path: 'size.x', value: { mode: 'fill' } });
    expect(between('failed', [size, write(note, '글자')], [width])).toEqual([
      '안내 / 크기 · 가로: 고정 100px → 영역 채우기',
    ]);
  });

  it('compares a part one side edits with the whole the other side sets as one value', () => {
    const leaf =
      (target: typeof guide, path: string, value: DesignJson): Edit =>
      (now) =>
        editDesignNode(now, scope, target, { kind: 'leaf', path, value });
    // The button that fits a layer between the margins writes the pixels, the width field the whole axis.
    const fit = leaf(guide, 'size.x.px', 358);
    const width: Edit = (now) =>
      sizeAxisChanges(findDesignNode(now, guide) ?? {}, 'x', 'fixed', { value: 240 }).reduce(
        (blocks, [path, value]) => leaf(guide, path, value)(blocks),
        [...now],
      );
    const color = paint({
      op: 'detailSet',
      parts: [{ collection: 'fills', id: 'f1' }],
      field: 'color',
      value: '#111',
    });
    const run: Edit = (now) =>
      editDesignPrecision(now, scope, note, {
        op: 'detailSet',
        parts: [{ collection: 'runs', id: 'r1' }],
        field: 'text',
        value: '가늘게',
      });
    const cases: [Edit, Edit, string, string, string][] = [
      [fit, width, '안내 / 크기 · 가로', '고정 358px', '고정 240px'],
      [
        color,
        leaf(guide, 'style.fills', [{ id: 'f1', kind: 'solid', color: '#222' }]),
        '안내 / 모양 · 채움 1 · 색',
        '#111',
        '#222',
      ],
      [
        run,
        leaf(note, 'text', { runs: [{ id: 'r1', text: '기울여' }] }),
        '도움말 / 문구 · 글자 구간 1 · 문구',
        '가늘게',
        '기울여',
      ],
      [
        leaf(guide, 'position.x.start', 16),
        leaf(guide, 'position', { mode: 'absolute', x: { start: 24 }, y: { start: 8 } }),
        '안내 / 위치 · 가로 · 시작',
        '16',
        '24',
      ],
      [
        color,
        paint({ op: 'detailRemove', parts: [{ collection: 'fills', id: 'f1' }] }),
        '안내 / 모양 · 채움 f1',
        '종류: solid, 색: #111',
        '삭제',
      ],
      [fit, clear('size'), '안내 / 크기', '가로: 고정 358px, 세로: 내용에 맞춤', '값 지움'],
    ];
    const other = write({ owner: 'login', node: 'go' }, '사이의 다른 변경');
    // The entry that went and the one that took its number are told apart.
    const replaced = leaf(guide, 'style.fills', [{ id: 'n1', kind: 'solid', color: '#222' }]);
    expect(between('failed', [color, other], [replaced])).toEqual([
      '안내 / 모양 · 채움 1: 없음 → 종류: solid, 색: #222',
      '안내 / 모양 · 채움 1 (f1): 종류: solid, 색: #111 → 없음',
    ]);
    for (const [part, whole, field, was, now] of cases) {
      expect(between('failed', [part, other], [whole])).toEqual([`${field}: ${was} → ${now}`]);
      const [parts, wholes] = [edited([part, other]), edited([whole, other])];
      const [before, after] = [wholes, parts].map((side) => side.find(({ id }) => id === 'failed'));
      if (before === undefined || after === undefined) throw new Error('no state');
      expect(lines(before, after, blocks)).toEqual([`${field}: ${now} → ${was}`]);
    }
  });

  it('does the same for the overrides of an instance', () => {
    const via = [{ owner: 'login', instance: 'go', component: 'button' }];
    const inner =
      (node: string, path: string, value: DesignJson): Edit =>
      (now) =>
        editDesignNode(
          now,
          { screen: 'login' },
          { owner: 'button', node, via },
          { kind: 'leaf', path, value },
        );
    expect(
      between(
        'login',
        [inner('caption', 'text', '첫 글자'), inner('body', 'visible', false)],
        [inner('caption', 'text', '둘째 글자')],
      ),
    ).toEqual(['계속 › 글자 / 문구: 첫 글자 → 둘째 글자']);
  });

  it('follows the entries of a list by their id', () => {
    const add = (id: string, color: string) =>
      paint({
        op: 'detailInsert',
        parents: [],
        collection: 'fills',
        at: { edge: 'last' },
        item: { id, kind: 'solid', color },
      });
    const remove = (id: string) => paint({ op: 'detailRemove', parts: [{ collection: 'fills', id }] });
    // The entry leaves no trace: it was only ever in this state.
    expect(between('failed', [add('a', '#111')], [add('b', '#222'), remove('a')])).toEqual([
      '안내 / 모양 · 채움 b: 없음 → 종류: solid, 색: #222',
      '안내 / 모양 · 채움 b · 자리: 없음 → 맨 뒤',
      '안내 / 모양 · 채움 a: 종류: solid, 색: #111 → 없음',
      '안내 / 모양 · 채움 a · 자리: 맨 뒤 → 없음',
    ]);
    expect(between('failed', [], [remove('f1')])).toEqual(['안내 / 모양 · 채움 f1: 화면과 같음 → 삭제']);
  });
});

describe('a list of state changes', () => {
  const target = { owner: 'login', node: 'guide' };
  const base = [screen([text('guide', '안내', '로그인하세요.')])];
  const at = { parent: { owner: 'login', node: 'canvas' }, edge: 'last' };
  const insert = (id: string, name: string): DesignObject => ({
    op: 'insert',
    at,
    node: text(id, name, '글'),
  });

  it('keeps the entries that stay when one before them goes', () => {
    const fill = (id: string): DesignObject => ({
      op: 'detailInsert',
      target,
      collection: 'fills',
      at: { edge: 'last' },
      item: { id, kind: 'solid', color: '#111' },
    });
    const row = (itemKey: string): DesignObject => ({
      op: 'itemInsert',
      target,
      prop: 'items',
      at: { edge: 'last' },
      item: { itemKey, fields: { text: itemKey } },
    });
    expect(lines(state([fill('a'), fill('b')]), state([fill('b')]), base)).toEqual([
      '안내 / 모양 · 채움 a: 종류: solid, 색: #111 → 없음',
      '안내 / 모양 · 채움 a · 자리: 맨 뒤 → 없음',
    ]);
    expect(lines(state([row('a'), row('b')]), state([row('b')]), base)).toEqual([
      '안내 / 입력값 · items a: itemKey: a, 항목 값: (문구: a) → 없음',
      '안내 / 입력값 · items a · 자리: 맨 뒤 → 없음',
    ]);
  });

  describe('on a layer without the list it edits', () => {
    const fill = { id: 'n1', kind: 'solid', color: '#111' };
    const add = (on: DesignObject, position: DesignObject = { edge: 'last' }): DesignObject => ({
      op: 'detailInsert',
      target: on,
      parents: [],
      collection: 'fills',
      at: position,
      item: fill,
    });
    const own = { owner: 'failed', node: 'a' };
    const layer = (fields: DesignObject): DesignObject => ({
      op: 'insert',
      at,
      node: text('a', '경고', '글', fields),
    });

    it('lists an entry added to a whole value that had no list', () => {
      const style = { op: 'leaf', target, path: 'style', value: { opacity: 1 } };
      const inputs = { op: 'leaf', target, path: 'inputs', value: { p1: '글' } };
      const row = { itemKey: 'k1', fields: { text: '가' } };
      const addRow = { op: 'itemInsert', target, prop: 'items', at: { edge: 'last' }, item: row };
      const added = '없음 → 종류: solid, 색: #111';
      expect(lines(state([style]), state([style, add(target)]), base)).toEqual([
        `안내 / 모양 · 채움: ${added}`,
      ]);
      // The entry it should follow is not there, so it goes to the end.
      expect(lines(state([style]), state([style, add(target, { after: 'gone' })]), base)).toEqual([
        `안내 / 모양 · 채움: ${added}`,
      ]);
      expect(lines(state([inputs]), state([inputs, addRow]), base)).toEqual([
        '안내 / 입력값 · 목록 항목: 없음 → itemKey: k1, 항목 값: (문구: 가)',
      ]);
    });

    it('lists an entry added to a layer of the state', () => {
      const positions: DesignObject[] = [{ edge: 'last' }, { after: 'gone' }];
      for (const position of positions) {
        expect(lines(state([layer({})]), state([layer({}), add(own, position)]), base)).toEqual([
          '경고 / 모양: 없음 → 채움: (종류: solid, 색: #111)',
        ]);
        const styled = layer({ style: { opacity: 1 } });
        expect(lines(state([styled]), state([styled, add(own, position)]), base)).toEqual([
          '경고 / 모양 · 채움: 없음 → 종류: solid, 색: #111',
        ]);
      }
    });

    it('lists nothing when the entry to move or remove is not there', () => {
      const part = { target: own, parts: [{ collection: 'fills', id: 'gone' }] };
      const row = { target: own, prop: 'items', itemKey: 'gone' };
      const edits: DesignObject[] = [
        { op: 'detailRemove', ...part },
        { op: 'detailMove', ...part, at: { edge: 'first' } },
        { op: 'itemRemove', ...row },
        { op: 'itemMove', ...row, at: { edge: 'first' } },
      ];
      const layers: DesignObject[] = [{}, { style: { opacity: 1 } }, { inputs: { p1: '글' } }];
      for (const fields of layers)
        for (const edit of edits)
          expect(lines(state([layer(fields)]), state([layer(fields), edit]), base)).toEqual([]);
      // It was only there in between.
      const gone = { op: 'detailRemove', target: own, parts: [{ collection: 'fills', id: 'n1' }] };
      expect(lines(state([layer({})]), state([layer({}), add(own), gone]), base)).toEqual([]);
    });
  });

  it('compares one entry of an instance list with the whole list', () => {
    const list = (word: string): DesignObject[] => [{ itemKey: 'k1', fields: { text: word } }];
    const owner = [
      screen([
        { id: 'guide', kind: 'instance', name: '목록', component: 'list', inputs: { items: list('가') } },
      ]),
    ];
    const entry = { op: 'itemSet', target, prop: 'items', itemKey: 'k1', field: 'text', value: '나' };
    const whole = { op: 'input', target, prop: 'items', value: list('다') };
    expect(lines(state([entry]), state([whole]), owner)).toEqual([
      '목록 / 입력값 · items 1 · 항목 값 · 문구: 나 → 다',
    ]);
  });

  it('reads the parts nobody edited from the component and what its instance sets', () => {
    const chip = design('chip', {
      kind: 'component',
      name: '칩',
      props: [{ id: 'look', name: '모양', type: 'choice', initial: 'plain' }],
      variants: [
        {
          when: { prop: 'look', choice: 'wide' },
          target: { owner: 'chip', node: 'in' },
          set: { size: { y: { mode: 'fixed', px: 50 } } },
        },
      ],
      root: box('out', '바깥', [
        text('in', '글자', '글', { size: { x: { mode: 'fixed', px: 10 }, y: { mode: 'hug' } } }),
      ]),
    });
    const owner = screen([
      { id: 'one', kind: 'instance', name: '칩 하나', component: 'chip', inputs: { look: 'wide' } },
    ]);
    const inner = {
      owner: 'chip',
      node: 'in',
      via: [{ owner: 'login', instance: 'one', component: 'chip' }],
    };
    const size = { x: { mode: 'fixed', px: 30 }, y: { mode: 'fixed', px: 50 } };
    expect(
      lines(
        state([{ op: 'leaf', target: inner, path: 'size.x.px', value: 20 }]),
        state([{ op: 'leaf', target: inner, path: 'size', value: size }]),
        [chip, owner],
      ),
    ).toEqual(['칩 하나 › 글자 / 크기 · 가로: 고정 20px → 고정 30px']);
  });

  it('says a value is missing inside an edit, and that the screen decides only where there is no edit', () => {
    const slot = (assignment: DesignObject) => state([{ op: 'slot', target, prop: 'icon', assignment }]);
    const move = (edge: DesignObject) =>
      state([{ op: 'move', target, at: { parent: { owner: 'login', node: 'canvas' }, ...edge } }]);
    expect(lines(move({ edge: 'last' }), move({ before: target }), base)).toEqual([
      '안내 / 옮긴 위치 · 바로 뒤 레이어: 없음 → 안내',
      '안내 / 옮긴 위치 · 자리: 맨 뒤 → 없음',
    ]);
    expect(lines(slot({ children: [] }), slot({ fallback: true }), base)).toEqual([
      '안내 / 슬롯 icon: (비어 있음) → 기본 내용',
    ]);
    const frame = (size: DesignObject) =>
      design('failed', { kind: 'state', screen: 'login', name: '실패', changes: [], frame: size });
    expect(lines(frame({ width: 390 }), frame({ width: 390, height: 900 }), base)).toEqual([
      '기기 틀 · 높이: 화면과 같음 → 900',
    ]);
  });

  it('lists a new order only when it changes the screen, by the names of the layers', () => {
    const edits: DesignObject[] = [
      { op: 'leaf', target, path: 'text', value: '다시 시도하세요.' },
      { op: 'hide', target },
    ];
    expect(lines(state(edits), state([...edits].reverse()), base)).toEqual([]);

    const layers = [insert('a', '경고'), insert('b', '배너'), insert('c', '배너')];
    expect(lines(state(layers), state([...layers].reverse()), base)).toEqual([
      '화면 / 하위 레이어 순서: 경고, 배너 (b), 배너 (c) → 배너 (c), 배너 (b), 경고',
    ]);
    const first: DesignObject = {
      op: 'insert',
      at: { ...at, edge: 'first' },
      node: text('d', '머리', '글'),
    };
    expect(lines(state([insert('a', '경고'), first]), state([first, insert('a', '경고')]), base)).toEqual([]);
  });

  it('reads an edit of a layer the state adds as a part of that layer', () => {
    const own = { owner: 'failed', node: 'a' };
    const says = (value: string) =>
      state([insert('a', '경고'), { op: 'leaf', target: own, path: 'text', value }]);
    expect(lines(says('첫 문구'), says('둘째 문구'), base)).toEqual(['경고 / 문구: 첫 문구 → 둘째 문구']);
  });
});

describe('a revision that converted a legacy flow', () => {
  const legacy = [
    { id: 'config', type: 'flowSettings', frame: 'phone', idPrefix: 'M', nextScreen: 3 },
    {
      id: 'memo',
      type: 'flowScreen',
      screenId: 'M-01',
      name: '메모',
      entry: '첫 화면',
      frame: 'custom',
      frameW: 400,
      frameH: 700,
      desc: '메모를 쓴다.',
    },
    {
      ...newElement('save', 'button', 400, 700),
      label: '저장',
      value: '저장하기',
      desc: '메모를 저장한다.',
      actions: [
        { when: '누르면', to: 'M-01', mode: 'same' },
        { when: '실패하면', to: 'M-09', mode: 'error' },
      ],
      states: ['저장 중'],
    },
  ] as Block[];
  const element = legacy[2] as Extract<Block, { type: 'flowElement' }>;
  /** The shape LegacyFlowUpgrade.kt of the server gives each block. */
  const converted = (label: string, frame: DesignObject, more: readonly DesignObject[] = []): Block[] => [
    design('config', { kind: 'settings', modelVersion: 4, frame: 'phone', idPrefix: 'M', nextScreen: 3 }),
    design('memo', {
      kind: 'screen',
      code: 'M-01',
      name: '메모',
      entry: '첫 화면',
      description: '메모를 쓴다.',
      frame,
      root: {
        kind: 'box',
        id: 'wire/root',
        layout: { mode: 'free' },
        children: [
          {
            kind: 'instance',
            id: 'save',
            name: '저장',
            component: 'wire:button',
            inputs: { label: '저장', value: label, look: element.look },
            position: { mode: 'absolute', x: { start: element.x }, y: { start: element.y } },
            size: { x: { mode: 'fixed', px: element.w }, y: { mode: 'fixed', px: element.h } },
          },
          ...more,
        ],
      },
    }),
    design('save', {
      kind: 'annotation',
      screen: 'memo',
      target: { owner: 'memo', node: 'save' },
      name: '저장',
      description: '메모를 저장한다.',
      enabled: true,
      legacyStateNames: ['저장 중'],
      actions: [
        { when: '누르면', to: { screen: 'memo' }, mode: 'same' },
        { when: '실패하면', to: { screen: { unresolvedName: 'M-09' } }, mode: 'error' },
      ],
    }),
  ];
  const changed = (before: readonly Block[], after: readonly Block[]) =>
    before.map((block, index) => {
      const next = after[index] ?? block;
      const row = { block: next, marker: 'modified', before: block } as const;
      const shown = describeBlock(row, historyNames(before), historyNames(after));
      expect(shown.sources).toHaveLength(2);
      expect(shown.note).toContain('원문');
      return shown.changes.map((change) => `${change.field}: ${change.before} → ${change.after}`);
    });

  it('lists only the new format when the meaning stayed', () => {
    const after = converted('저장하기', { width: 400, height: 700 });
    expect(changed(legacy, after)).toEqual([
      ['블록 종류: 구형 설정 → 설정'],
      ['블록 종류: 구형 화면 → 화면'],
      ['블록 종류: 구형 요소 → 주석'],
    ]);
    expect(changed(after, legacy)[2]).toEqual(['블록 종류: 주석 → 구형 요소']);
  });

  it('lists what really changed along with the format', () => {
    expect(changed(legacy, converted('보관하기', { width: 400, height: 800 }))).toEqual([
      ['블록 종류: 구형 설정 → 설정'],
      ['블록 종류: 구형 화면 → 화면', '틀 높이: 700 → 800'],
      ['블록 종류: 구형 요소 → 주석', '화면 글자: 저장하기 → 보관하기'],
    ]);
  });

  it('reads the words of an element that became another kind of layer', () => {
    const after = converted('저장하기', { width: 400, height: 700 });
    const [settings, , annotation] = after;
    const button = {
      id: 'save',
      kind: 'box',
      name: '저장',
      library: { component: 'wa-button', text: '저장하기' },
      position: { mode: 'absolute', x: { start: element.x }, y: { start: element.y } },
      size: { x: { mode: 'fixed', px: element.w }, y: { mode: 'fixed', px: element.h } },
    };
    const memo = design('memo', {
      kind: 'screen',
      code: 'M-01',
      name: '메모',
      root: box('r', '화면', [button]),
    });
    // Neither the value nor the fields the layer has no place for, such as list items, count as changed.
    expect(changed(legacy, [settings, memo, annotation] as Block[])[2]).toEqual([
      '블록 종류: 구형 요소 → 주석',
      '종류: 버튼 → 상자',
      '모양: primary → 없음',
    ]);
  });

  it('lists a new name of an element once, with the element', () => {
    const renamed = JSON.parse(
      JSON.stringify(converted('저장하기', { width: 400, height: 700 })).replaceAll(
        '"name":"저장"',
        '"name":"보관"',
      ),
    ) as Block[];
    expect(changed(legacy, renamed).slice(1)).toEqual([
      ['블록 종류: 구형 화면 → 화면'],
      ['블록 종류: 구형 요소 → 주석', '이름: 저장 → 보관'],
    ]);
  });

  it('lists elements that came, went or changed their order on the screen', () => {
    const second = { ...newElement('open', 'link', 400, 700), label: '열기' };
    const third = { ...newElement('gone', 'link', 400, 700), label: '사라짐' };
    const frame = { width: 400, height: 700 };
    const open = { id: 'open', kind: 'instance', name: '열기', component: 'wire:link' };
    const added = text('new', '새 글', '글', {});
    const swapped = converted('저장하기', frame, [open]).map((block) => {
      if (block.type !== 'flowDesign' || block.design.kind !== 'screen') return block;
      const root = block.design.root as DesignObject;
      const children = [added, ...[...(root.children as readonly DesignObject[])].reverse()];
      return { ...block, design: { ...block.design, root: { ...root, children } } };
    });
    expect(changed([...legacy, second, third], swapped)[1]).toEqual([
      '블록 종류: 구형 화면 → 화면',
      '요소 새 글: 없음 → 이름: 새 글',
      '요소 사라짐: 이름: 사라짐 → 없음',
      '요소 순서: 저장, 열기 → 열기, 저장',
    ]);
  });
});

describe('a block it cannot read', () => {
  it('offers the source of an unknown kind and of a screen without its layers', () => {
    const future = design('future', { kind: 'constructor', steps: [] });
    expect(detail(null, future)).toMatchObject({
      kind: '알 수 없는 종류 constructor',
      sources: [{ block: future }],
    });
    const broken = design('login', { kind: 'screen', code: 'L-01', name: '로그인' });
    expect(detail(screen([]), broken).sources).toHaveLength(2);
    const names = historyNames([future]);
    expect(describeBlock({ block: future, marker: null, before: null }, names, names).sources).toHaveLength(
      1,
    );
  });

  it('offers both sources when the server marks a block whose values are equal', () => {
    expect(detail(screen([]), screen([]))).toMatchObject({ changes: [], sources: [{}, {}] });
  });
});

/** Every copy of the value with one leaf changed or one field or entry left out. */
function mutations(value: DesignJson): DesignJson[] {
  if (Array.isArray(value)) {
    const items = value as readonly DesignJson[];
    return items.flatMap((item, index) => [
      items.filter((_, at) => at !== index),
      ...mutations(item).map((next) => items.map((other, at) => (at === index ? next : other))),
    ]);
  }
  if (isDesignObject(value))
    return Object.entries(value).flatMap(([key, item]) => [
      Object.fromEntries(Object.entries(value).filter(([name]) => name !== key)),
      ...mutations(item).map((next) => ({ ...value, [key]: next })),
    ]);
  if (typeof value === 'string') return [`${value}~`];
  return typeof value === 'number' ? [value + 1] : [!value];
}

it('never hides a change: any single edit of a readable design is listed', () => {
  const target = { owner: 'login', node: 'guide' };
  const fill = { id: 'f1', kind: 'solid', color: '#fff' };
  const designs: Block[] = [
    screen([
      text('guide', '안내', { runs: [{ id: 'r1', text: '굵게', style: { weight: 700 } }] }),
      text('plain', '글', '글', {
        position: { mode: 'absolute', x: { start: 18 }, y: { start: { percent: 10 } } },
        style: { fills: [fill], radius: { topLeft: 8 }, text: { color: { token: 'ink' }, size: 14 } },
      }),
      {
        id: 'go',
        kind: 'instance',
        name: '계속',
        component: 'button',
        inputs: { p1: '계속', items: [{ itemKey: 'k1', fields: { text: '가' } }] },
        slots: { icon: [text('slot-text', '슬롯 글', '글')] },
        overrides: [
          { op: 'set', target, fields: { visible: false } },
          { op: 'slot', target, prop: 'icon', assignment: { children: [text('o', '덮은 글', '글')] } },
        ],
      },
      {
        id: 'mask',
        kind: 'mask',
        name: '가림',
        source: text('m', '원본', '글'),
        children: [text('n', '속', '글')],
      },
    ]),
    state([
      { op: 'set', target, fields: { visible: true, size: { x: { mode: 'hug', max: 10 } } } },
      { op: 'mask', target, path: 'style.fill' },
      { op: 'run', target, run: 'r1', fields: { text: '글' } },
      { op: 'detailSet', target, parts: [{ collection: 'fills', id: 'f1' }], field: 'color', value: '#000' },
      { op: 'itemInsert', target, prop: 'items', at: { edge: 'last' }, item: { itemKey: 'k2', fields: {} } },
      { op: 'move', target, at: { parent: target, edge: 'first' } },
      {
        op: 'insert',
        at: { parent: target, edge: 'last' },
        node: box('in', '상자', [text('x', '속', '글')]),
      },
    ]),
    design('note', {
      kind: 'annotation',
      screen: 'login',
      name: '글',
      description: '설명',
      target: { ...target, via: [{ owner: 'login', instance: 'go', component: 'button' }] },
      actions: [{ when: '누르면', to: { screen: 'login', state: 'failed' }, mode: 'page' }],
      legacyStateNames: ['오류'],
    }),
    design('button', {
      kind: 'component',
      name: '버튼',
      props: [{ id: 'p1', name: '글자', type: 'choice', choices: [{ id: 'a', name: '가' }] }],
      variants: [{ when: { prop: 'p1', choice: 'a' }, target, set: { style: { opacity: 0.5 } } }],
      root: box('body', '몸통', [text('caption', '글자', '글')]),
    }),
  ];
  const silent = designs.flatMap((before) => {
    if (before.type !== 'flowDesign') return [];
    const { kind, root, changes: edits } = before.design;
    return mutations(before.design)
      .filter((next): next is DesignObject => isDesignObject(next))
      .filter((next) => next.kind === kind && !root === !next.root && !edits === !next.changes)
      .filter((next) => {
        const { changes } = detail(before, { ...before, design: next }, designs);
        const equalSides = changes.some((change) => change.before === change.after);
        return equalSides || changes.length === 0;
      })
      .map((next) => JSON.stringify(next));
  });
  expect(silent).toEqual([]);
});
