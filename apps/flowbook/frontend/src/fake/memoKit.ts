/* 메모 스페이스의 디자인 시스템. 서버가 주는 JSON과 같은 모양이다. */

const states = (...names: string[]) => ['DEFAULT', ...names];
const text = (name: string, required = false) => ({ name, type: 'TEXT', ...(required && { required }) });
const choice = (name: string, ...options: string[]) => ({
  name,
  type: 'CHOICE',
  options,
  default: options[0],
});
const slot = (name: string, ...accepts: string[]) => ({ name, accepts });
const everything = [
  ...['ACTION', 'LINK', 'INPUT', 'CHOICE', 'NAVIGATION', 'HEADING', 'BODY', 'MEDIA', 'LIST', 'TABLE'],
  ...['FORM', 'DIALOG', 'ALERT', 'CHART', 'GROUP', 'LAYOUT'],
];

export const memoTokens = [
  { name: 'ink', kind: 'COLOR', value: 'light-dark(#1c2330, #eef1f6)', usage: '본문과 제목 글자' },
  { name: 'muted', kind: 'COLOR', value: 'light-dark(#5a6475, #a9b3c4)', usage: '덜 중요한 설명' },
  { name: 'paper', kind: 'COLOR', value: 'light-dark(#ffffff, #14181f)', usage: '화면 바탕' },
  { name: 'surface', kind: 'COLOR', value: 'light-dark(#f3f5f9, #1f2530)', usage: '카드와 입력칸 바탕' },
  { name: 'line', kind: 'COLOR', value: 'light-dark(#d5dbe6, #374152)', usage: '구분선과 테두리' },
  { name: 'accent', kind: 'COLOR', value: 'light-dark(#3b4fd8, #9daaff)', usage: '주요 동작' },
  { name: 'on-accent', kind: 'COLOR', value: 'light-dark(#ffffff, #10164a)', usage: '주요 동작 위의 글자' },
  {
    name: 'danger',
    kind: 'COLOR',
    value: 'light-dark(#b3261e, #ffb4ab)',
    usage: '되돌릴 수 없는 동작과 오류',
  },
  { name: 'title', kind: 'TEXT', value: '700 22px/30px system-ui, sans-serif', usage: '화면 제목' },
  { name: 'body', kind: 'TEXT', value: '400 16px/24px system-ui, sans-serif', usage: '본문' },
  { name: 'label', kind: 'TEXT', value: '600 15px/20px system-ui, sans-serif', usage: '버튼과 이름표' },
  { name: 'caption', kind: 'TEXT', value: '400 13px/18px system-ui, sans-serif', usage: '보조 설명' },
  { name: 'gap', kind: 'SPACE', value: '16px', usage: '부품 사이' },
  { name: 'gap-small', kind: 'SPACE', value: '8px', usage: '부품 안의 간격' },
  { name: 'round', kind: 'RADIUS', value: '10px', usage: '버튼, 입력칸, 카드' },
  { name: 'raised', kind: 'SHADOW', value: '0 8px 24px rgb(0 0 0 / 18%)', usage: '떠 있는 대화상자' },
];

export const memoParts = [
  {
    id: 'page',
    name: '화면 틀',
    role: 'LAYOUT',
    whenToUse: '화면 전체를 위에서 아래로 쌓을 때',
    whenNotToUse: '화면 안의 작은 묶음을 만들 때',
    states: states(),
    inputs: [],
    slots: [slot('content', ...everything)],
    look: {
      html: '<main><slot name="content"></slot></main>',
      css: `:host { min-height: 100%; background: var(--paper); color: var(--ink); }
main { display: flex; flex-direction: column; gap: var(--gap); padding: 24px 20px; }`,
    },
  },
  {
    id: 'bar',
    name: '위쪽 줄',
    role: 'LAYOUT',
    whenToUse: '제목과 동작을 한 줄에 둘 때',
    whenNotToUse: '세로로 쌓을 때',
    states: states(),
    inputs: [],
    slots: [slot('start', 'HEADING'), slot('end', 'ACTION')],
    look: {
      html: '<header><slot name="start"></slot><div class="end"><slot name="end"></slot></div></header>',
      css: `header { display: flex; align-items: center; justify-content: space-between; gap: var(--gap-small); }
.end { display: flex; gap: var(--gap-small); }`,
    },
  },
  {
    id: 'title',
    name: '화면 제목',
    role: 'HEADING',
    whenToUse: '화면이 무엇인지 알릴 때. 화면마다 하나만 쓴다.',
    whenNotToUse: '카드나 줄의 제목',
    states: states(),
    inputs: [text('text', true)],
    look: { html: '<h1>{{text}}</h1>', css: 'h1 { margin: 0; font: var(--title); color: var(--ink); }' },
  },
  {
    id: 'paragraph',
    name: '문단',
    role: 'BODY',
    whenToUse: '설명을 보일 때',
    whenNotToUse: '오류나 진행을 알릴 때',
    states: states(),
    inputs: [text('text', true), choice('tone', 'plain', 'quiet')],
    look: {
      html: '<p>{{text}}</p>',
      css: 'p { margin: 0; font: var(--body); color: var(--ink); }\n:host([tone="quiet"]) p { color: var(--muted); }',
    },
  },
  {
    id: 'button',
    name: '버튼',
    role: 'ACTION',
    whenToUse: '누르면 일이 일어날 때',
    whenNotToUse: '다른 화면을 소개할 때',
    states: states('DISABLED', 'BUSY'),
    inputs: [
      text('label', true),
      choice('variant', 'plain', 'primary', 'danger'),
      { name: 'wide', type: 'FLAG' },
    ],
    look: {
      html: '<button><span class="busy" aria-hidden="true">···</span>{{label}}</button>',
      css: `:host { display: inline-block; }
:host([wide]) { display: block; }
:host([wide]) button { width: 100%; }
button { min-height: 44px; padding: 0 16px; border: 1px solid var(--line); border-radius: var(--round); background: var(--surface); color: var(--ink); font: var(--label); cursor: pointer; }
button:hover { border-color: var(--ink); }
button:focus-visible { outline: 3px solid var(--accent); outline-offset: 2px; }
.busy { display: none; margin-right: 6px; }
:host([variant="primary"]) button { border-color: transparent; background: var(--accent); color: var(--on-accent); }
:host([variant="danger"]) button { border-color: var(--danger); background: transparent; color: var(--danger); }
:host([state="disabled"]) button, :host([state="busy"]) button { opacity: 0.55; cursor: not-allowed; }
:host([state="busy"]) .busy { display: inline; }`,
    },
  },
  {
    id: 'text-field',
    name: '글자 입력칸',
    role: 'INPUT',
    whenToUse: '한 줄이나 여러 줄 글자를 받을 때',
    whenNotToUse: '정해진 값에서 고를 때',
    states: states('DISABLED', 'ERROR'),
    inputs: [
      text('label', true),
      text('value'),
      text('hint'),
      text('error'),
      { name: 'multiline', type: 'FLAG' },
    ],
    look: {
      html: `<label><span class="name">{{label}}</span>
<input data-when="multiline=false" type="text" placeholder="{{hint}}" value="{{value}}">
<textarea data-when="multiline" placeholder="{{hint}}">{{value}}</textarea>
<span class="error" data-when="error" role="alert">{{error}}</span></label>`,
      css: `label { display: grid; gap: 6px; font: var(--body); color: var(--ink); }
.name { font: var(--label); }
input, textarea { width: 100%; box-sizing: border-box; padding: 10px 12px; border: 1px solid var(--line); border-radius: var(--round); background: var(--surface); color: inherit; font: inherit; }
textarea { min-height: 160px; }
.error { font: var(--caption); color: var(--danger); }
:host([state="error"]) input, :host([state="error"]) textarea { border-color: var(--danger); }
:host([state="disabled"]) label { opacity: 0.55; }`,
    },
  },
  {
    id: 'form',
    name: '입력 양식',
    role: 'FORM',
    whenToUse: '값을 받아 저장할 때',
    whenNotToUse: '검색처럼 한 칸만 받을 때',
    states: states(),
    slots: [slot('fields', 'INPUT', 'CHOICE'), slot('actions', 'ACTION')],
    look: {
      html: '<section><div class="fields"><slot name="fields"></slot></div><div class="actions"><slot name="actions"></slot></div></section>',
      css: 'section, .fields { display: grid; gap: var(--gap); }\n.actions { display: flex; gap: var(--gap-small); justify-content: flex-end; }',
    },
  },
  {
    id: 'note-list',
    name: '메모 목록',
    role: 'LIST',
    whenToUse: '메모를 줄로 늘어놓을 때',
    whenNotToUse: '표처럼 열을 견줘야 할 때',
    states: states(),
    slots: [slot('rows', 'GROUP')],
    look: {
      html: '<div role="list"><slot name="rows"></slot></div>',
      css: 'div { display: grid; gap: var(--gap-small); }',
    },
  },
  {
    id: 'note-row',
    name: '메모 한 줄',
    role: 'GROUP',
    whenToUse: '메모 하나의 제목과 날짜를 보일 때',
    whenNotToUse: '메모 내용을 모두 보일 때',
    states: states('SELECTED'),
    inputs: [text('title', true), text('date'), { name: 'photo', type: 'IMAGE' }],
    slots: [slot('actions', 'ACTION')],
    look: {
      html: `<article role="listitem"><img data-when="photo" src="{{photo}}" alt="">
<div class="words"><strong>{{title}}</strong><small data-when="date">{{date}}</small></div><slot name="actions"></slot></article>`,
      css: `article { display: flex; align-items: center; gap: 12px; padding: 12px; border: 1px solid var(--line); border-radius: var(--round); background: var(--surface); }
img { width: 44px; height: 44px; border-radius: 6px; object-fit: cover; }
.words { display: grid; flex: 1 1 0; min-width: 0; }
strong { overflow: hidden; font: var(--label); text-overflow: ellipsis; white-space: nowrap; }
small { font: var(--caption); color: var(--muted); }
:host([state="selected"]) article { border-color: var(--accent); }`,
    },
  },
  {
    id: 'notice',
    name: '알림',
    role: 'ALERT',
    whenToUse: '비어 있음, 진행, 실패를 알릴 때',
    whenNotToUse: '늘 보이는 설명',
    states: states(),
    inputs: [text('text', true), text('detail'), choice('tone', 'info', 'danger')],
    look: {
      html: '<div role="status"><strong>{{text}}</strong><p data-when="detail">{{detail}}</p></div>',
      css: `div { display: grid; gap: 4px; padding: 20px; border: 1px dashed var(--line); border-radius: var(--round); text-align: center; color: var(--ink); }
strong { font: var(--label); }
p { margin: 0; font: var(--caption); color: var(--muted); }
:host([tone="danger"]) div { border-color: var(--danger); color: var(--danger); }`,
    },
  },
  {
    id: 'dialog',
    name: '확인 대화상자',
    role: 'DIALOG',
    whenToUse: '하던 일을 멈추고 확인받을 때',
    whenNotToUse: '결과를 알리기만 할 때',
    states: states('BUSY'),
    inputs: [text('title', true), text('text')],
    slots: [slot('actions', 'ACTION')],
    look: {
      html: '<section role="dialog" aria-label="{{title}}"><h2>{{title}}</h2><p data-when="text">{{text}}</p><div class="actions"><slot name="actions"></slot></div></section>',
      css: `section { display: grid; gap: 12px; max-width: 320px; padding: 24px; border-radius: 16px; background: var(--paper); color: var(--ink); box-shadow: var(--raised); }
h2 { margin: 0; font: var(--label); }
p { margin: 0; font: var(--body); color: var(--muted); }
.actions { display: flex; justify-content: flex-end; gap: var(--gap-small); }`,
    },
  },
  {
    id: 'photo-grid',
    name: '사진 모음',
    role: 'MEDIA',
    whenToUse: '메모에 붙은 사진을 보일 때',
    whenNotToUse: '사진이 한 장일 때',
    states: states(),
    inputs: [{ name: 'photo', type: 'IMAGE', required: true }, text('caption')],
    // 거르기가 어떻게 보이는지 확인하려고 받지 않는 것을 일부러 섞었다.
    look: {
      html: '<figure onclick="alert(1)"><img src="{{photo}}" alt="{{caption}}"><figcaption>{{caption}}</figcaption><script>alert(1)</script></figure>',
      css: `figure { margin: 0; animation: spin 1s; }
img { width: 100%; border-radius: var(--round); }
figcaption { font: var(--caption); color: #ff0000; }
@import url("https://example.com/x.css");`,
    },
  },
];
