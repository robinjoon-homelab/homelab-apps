import { describe, expect, it } from 'vitest';
import { filterCss } from './style';
import { isUsableToken } from './value';

const tokens = new Set(['ink', 'line', 'body', 'raised', 'gap']);
const kept = (css: string) => filterCss(css, tokens).css.replace(/\s+/g, ' ');
const removed = (css: string) => filterCss(css, tokens).removed;

describe('부품 스타일 거르기', () => {
  it.each([
    ':host { display: flex; gap: var(--gap); }',
    ':host([variant="primary"]) { background: var(--ink); color: inherit; }',
    ':host([state="busy"]) button:not(.quiet):hover { opacity: 0.5; }',
    'ul > li:nth-child(2n + 1), li + li { border-top: 1px solid var(--line); }',
    '.row .label::before { content: "* "; }',
    '::slotted(*) { flex: 1 1 0; min-width: calc(50% - var(--gap)); }',
    'button { font: var(--body); box-shadow: var(--raised); transform: translateY(-1px); }',
    'table { position: sticky; top: 0; grid-template-columns: repeat(3, minmax(0, 1fr)); }',
    'p { text-align: center; white-space: nowrap; text-decoration: underline dotted currentColor; }',
  ])('허용한 규칙은 그대로 둔다: %s', (css) => {
    expect(removed(css)).toEqual([]);
    expect(kept(css).replace(/[;\s]/g, '')).toBe(css.replace(/[;\s]/g, ''));
  });

  it.each([
    ['외부 주소', 'p { background: url(https://evil.example/x.png); }', 'value'],
    ['대소문자와 공백을 섞은 외부 주소', 'p { background-color: U\\52L("//evil.example"); }', 'value'],
    ['image-set', 'p { background: image-set("https://evil.example" 1x); }', 'value'],
    ['바깥 스타일', '@import "https://evil.example/x.css";', 'atRule'],
    ['글꼴', '@font-face { font-family: x; src: url(//evil.example); }', 'atRule'],
    ['움직임', '@keyframes spin { to { transform: rotate(1turn); } }', 'atRule'],
    ['화면에 붙는 위치', 'p { position: fixed; }', 'value'],
    ['직접 적은 색', 'p { color: #ff0000; }', 'value'],
    ['색 이름', 'p { border: 1px solid red; }', 'value'],
    ['토큰이 아닌 글자 크기', 'p { font-size: 14px; }', 'value'],
    ['토큰이 아닌 그림자', 'p { box-shadow: 0 0 9px var(--ink); }', 'value'],
    ['토큰의 대체값', 'p { color: var(--ink, red); }', 'value'],
    ['모르는 토큰', 'p { color: var(--ui-accent); }', 'token'],
    ['변수 선언', ':host { --ink: red; }', 'property'],
    ['움직임 속성', 'p { animation: spin 1s; }', 'property'],
    ['강제 우선', 'p { display: none !important; }', 'value'],
    ['창 크기 단위', 'p { width: 100vw; }', 'value'],
    ['함수를 숨긴 배치 값', 'p { width: expression(alert(1)); }', 'value'],
    ['바깥 요소를 고르는 선택자', ':host-context(body) { color: inherit; }', 'selector'],
    ['다른 부품 안을 고르는 선택자', '::part(label) { color: inherit; }', 'selector'],
    [':has', 'div:has(input) { color: inherit; }', 'selector'],
    ['자리의 특정 요소', '::slotted(.x) { color: inherit; }', 'selector'],
    ['모르는 태그', 'script { display: block; }', 'selector'],
    ['역슬래시가 든 글자', 'p::before { content: "\\7d"; }', 'value'],
    ['겹친 규칙', 'p { color: inherit; & b { color: inherit; } }', 'nestedRule'],
  ])('%s을 뺀다', (_, css, what) => {
    expect(removed(css).map((removal) => removal.what)).toContain(what);
    expect(kept(css)).not.toMatch(
      /evil|fixed|red|url|import|expression|!|host-context|::part|has\(|slotted|script/i,
    );
  });

  it('글자 안의 중괄호나 닫지 않은 규칙으로 다음 규칙을 삼키거나 끼워 넣지 못한다', () => {
    const css = 'p::before { content: "} body { position: fixed"; } em { display: block; }';
    expect(kept(css)).toBe('em { display: block }');
    expect(removed('em { display: block; } p { color: inherit; ').map((removal) => removal.what)).toEqual([
      'brokenCss',
    ]);
    expect(kept('p { color: inherit } } em { display: block }')).toBe('p { color: inherit }');
  });

  it('선택자 하나만 틀려도 그 규칙 전체를 빼고 다음 규칙은 남긴다', () => {
    expect(kept('p, script { display: block } em { display: inline }')).toBe('em { display: inline }');
  });

  it('선언 하나가 틀리면 그 선언만 뺀다', () => {
    expect(kept('p { display: block; color: red; margin: 4px }')).toBe('p { display: block; margin: 4px }');
  });

  it('크기 한도를 넘으면 모두 뺀다', () => {
    const { css, removed: found } = filterCss('p { display: block } '.repeat(500), tokens);
    expect(css).toBe('');
    expect(found.map((removal) => removal.what)).toEqual(['size']);
  });
});

describe('부품을 숨기는 스타일', () => {
  it.each([
    ':host { display: none; }',
    ':host { visibility: hidden; }',
    ':host { opacity: 0; }',
    ':host { opacity: 0.0; }',
    ':host { opacity: 0%; }',
    ':host(*) { display: none; }',
    'p, :host { display: NONE; }',
  ])('조건 없이 호스트를 숨기지 못한다: %s', (css) => {
    expect(kept(css)).toBe('');
    expect(removed(css).map((removal) => removal.what)).toEqual(['hiddenHost']);
  });

  it.each([
    ':host([state="busy"]) { display: none; }',
    ':host { opacity: 0.5; display: flex; }',
    '.busy { display: none; opacity: 0; }',
  ])('조건이 있거나 안쪽 요소면 받는다: %s', (css) => {
    expect(removed(css)).toEqual([]);
  });
});

describe('주석과 긴 공백', () => {
  it('닫지 않은 주석 뒤를 버리고 알린다', () => {
    const css = 'em { display: block } p { margin: 0px /* 1px; }\np { display: flex; }';
    expect(kept(css)).toBe('em { display: block }');
    expect(removed(css).map((removal) => removal.what)).toEqual(['brokenCss', 'brokenCss']);
  });

  it('따옴표 안의 주석 표시는 글자다', () => {
    expect(kept('p::before { content: "/*"; } em { display: block; }')).toBe(
      'p::before { content: "/*" } em { display: block }',
    );
    expect(isUsableToken('ink', '1px /* x')).toBe(false);
  });

  it('공백이 긴 선택자도 금방 읽는다', () => {
    const wide = ' '.repeat(7900);
    const started = performance.now();
    for (const css of [
      `p:not([role="a${wide}b"]) { display: block; }`,
      `p${wide}em { display: block; }`,
      `p${wide}> > em { display: block; }`,
      `p[role${wide}!] { display: block; }`,
    ]) {
      filterCss(css, tokens);
    }
    // 고치기 전에는 첫 줄 하나에 2초가 넘게 걸렸다.
    expect(performance.now() - started).toBeLessThan(500);
    expect(removed(`p:not([role="a${wide}b"]) { display: block; }`)).toEqual([]);
  });

  it('결합자 앞뒤의 공백과 줄바꿈을 받고, 빠지거나 겹친 결합자는 뺀다', () => {
    expect(removed('ul>li, ul >\n li, ul\tli { display: block; }')).toEqual([]);
    for (const selector of ['> li', 'ul >', 'ul > > li', 'ul + ~ li']) {
      expect(removed(`${selector} { display: block; }`).map((removal) => removal.what)).toEqual(['selector']);
    }
  });
});

describe('토큰 값', () => {
  it.each([
    ['ink', 'light-dark(#1f2328, #f0f3f6)'],
    ['본문', '600 16px/24px system-ui, "Noto Sans KR", sans-serif'],
    ['raised', '0 1px 2px rgb(0 0 0 / 20%)'],
    ['gap', '16px'],
  ])('%s: %s', (name, value) => {
    expect(isUsableToken(name, value)).toBe(true);
  });

  it.each([
    ['ink', 'url(https://evil.example)'],
    ['ink', 'red; background: blue'],
    ['ink', 'red } body { color: red'],
    ['ink', 'var(--ui-accent)'],
    ['ink', ''],
    ['a b', 'red'],
    ['a}b', 'red'],
  ])('쓸 수 없는 토큰 %s: %s', (name, value) => {
    expect(isUsableToken(name, value)).toBe(false);
  });
});
