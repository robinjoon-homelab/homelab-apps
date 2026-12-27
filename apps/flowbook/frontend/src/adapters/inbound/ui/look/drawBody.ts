import type { Exemption, FlowElement, PartUse } from '../../../../domain/flow/flow';
import { elementName } from '../../../../domain/flow/describe';
import type { InputValue } from '../../../../domain/kit/kit';
import { filledInputs } from '../../../../domain/kit/kit';
import { canMarkHost } from '../../../../domain/look/allowed';
import type { MarkupElement } from '../../../../domain/look/markup';
import { attaches, fill, holds } from '../../../../domain/look/markup';
import { drawPieces, measurePaths } from './drawPieces';
import { unseenParts } from './unseen';
import type { PreparedKit, PreparedPart } from './preparedKit';
import { hostSheet, pieceSheet } from './sheets';

const SVG = 'http://www.w3.org/2000/svg';

export interface DrawContext {
  readonly kit: PreparedKit;
  readonly assetUrl: (asset: string) => string;
  /** 누르면 어디론가 가는 요소인지. 키보드로도 누를 수 있게 만들 때 쓴다. */
  readonly leads: (element: FlowElement) => boolean;
}

export interface Drawn {
  /** 맨 위 요소들. 숨긴 것은 없다. */
  readonly roots: readonly HTMLElement[];
  readonly elements: ReadonlyMap<HTMLElement, FlowElement>;
  readonly hosts: ReadonlyMap<string, HTMLElement>;
  /** 모양의 일부를 걸러낸 요소. */
  readonly filtered: ReadonlySet<string>;
  /** 이동이 있는 요소마다 키보드 초점을 받을 곳. */
  readonly controls: ReadonlyMap<string, HTMLElement>;
  /** 예외 비율에서 세는 부품. */
  readonly counted: ReadonlyMap<string, HTMLElement>;
}

/** 본문을 호스트 요소의 나무로 만든다. 아직 문서에 붙이지 않는다. */
export function drawBody(top: readonly FlowElement[], context: DrawContext): Drawn {
  const elements = new Map<HTMLElement, FlowElement>();
  const hosts = new Map<string, HTMLElement>();
  const controls = new Map<string, HTMLElement>();
  const counted = new Map<string, HTMLElement>();
  const filtered = new Set<string>();
  const draw = (element: FlowElement): HTMLElement | null => {
    if (element.hidden) return null;
    const host = element.type === 'part' ? drawPart(element, context, draw) : drawExemption(element, context);
    if (context.leads(element)) {
      host.dataset.leads = '';
      controls.set(element.el, controlOf(host, elementName(element, context.kit)));
    }
    if (element.type === 'part') {
      const prepared = context.kit.part(element.part);
      if (prepared !== undefined && prepared.removed.length > 0) filtered.add(element.el);
      if (prepared?.part.role !== 'LAYOUT') counted.set(element.el, host);
    }
    elements.set(host, element);
    hosts.set(element.el, host);
    return host;
  };
  return {
    roots: top.map(draw).filter((host) => host !== null),
    elements,
    hosts,
    filtered,
    controls,
    counted,
  };
}

/** 문서에 붙인 뒤에야 알 수 있는 것. */
export interface DrawReport {
  /** 이동이 있는데 키보드로는 누를 수 없는 요소들. 다른 길로 따라갈 수 있게 보여 줘야 한다. */
  readonly unreachable: readonly string[];
  /** 그렸지만 사람 눈에 보이지 않는 부품들. 배치 부품은 규칙이 세지 않으므로 뺀다. */
  readonly unseen: readonly string[];
}

/** 문서에 붙은 뒤에 할 일. 경로의 크기를 맞추고 실제로 어떻게 그려졌는지 살핀다. */
export function finishDrawing(drawn: Drawn, surface: HTMLElement): DrawReport {
  measurePaths(
    [...drawn.elements].filter(([, element]) => element.type === 'exception').map(([host]) => host),
  );
  return {
    // 부품의 스타일이 버튼을 숨겼거나 호스트가 상자를 만들지 않으면 초점을 받지 못한다.
    unreachable: [...drawn.controls].filter(([, control]) => !canFocus(control)).map(([el]) => el),
    unseen: unseenParts(drawn.counted, surface.getBoundingClientRect()),
  };
}

function canFocus(control: HTMLElement): boolean {
  // jsdom에는 이 함수가 없다.
  const visible = (control as Partial<HTMLElement>).checkVisibility;
  return visible === undefined || visible.call(control, { visibilityProperty: true });
}

function newHost(sheet: CSSStyleSheet): { readonly host: HTMLElement; readonly shadow: ShadowRoot } {
  const host = document.createElement('flow-part');
  const shadow = host.attachShadow({ mode: 'open' });
  shadow.adoptedStyleSheets = [hostSheet(), sheet];
  return { host, shadow };
}

function drawPart(
  use: PartUse,
  context: DrawContext,
  draw: (element: FlowElement) => HTMLElement | null,
): HTMLElement {
  const prepared = context.kit.part(use.part);
  if (prepared === undefined) return placeholder(`디자인 시스템에 없는 부품: ${use.part}`);
  // 부품의 스타일을 붙이지 않아야 이 안내를 숨기지 못한다.
  if (prepared.root === null) return placeholder(`그릴 수 없는 부품: ${prepared.part.name}`);
  const inputs = filledInputs(prepared.part, use.inputs);
  const { host, shadow } = newHost(prepared.sheet);
  markHost(host, use, prepared, inputs);
  const root = build(prepared.root, inputs, context);
  if (root !== null) shadow.append(root);
  for (const [slot, children] of Object.entries(use.slots)) {
    for (const child of children) {
      const drawn = draw(child);
      if (drawn === null) continue;
      drawn.slot = slot;
      host.append(drawn);
    }
  }
  return host;
}

function markHost(
  host: HTMLElement,
  use: PartUse,
  prepared: PreparedPart,
  inputs: ReadonlyMap<string, InputValue>,
): void {
  if (use.state !== 'DEFAULT') host.setAttribute('state', use.state.toLowerCase());
  for (const input of prepared.part.inputs) {
    const value = inputs.get(input.name);
    if ((input.type !== 'CHOICE' && input.type !== 'FLAG') || !canMarkHost(input.name)) continue;
    if (value !== undefined && typeof value !== 'object') {
      host.setAttribute(input.name, value === true ? '' : String(value));
    }
  }
}

/** 거르기를 지난 모양으로만 새 노드를 만든다. 입력값은 글자와 속성 값으로만 들어간다. */
function build(
  markup: MarkupElement,
  inputs: ReadonlyMap<string, InputValue>,
  context: DrawContext,
): Element | null {
  if (!holds(markup.when, inputs)) return null;
  const element = markup.svg ? document.createElementNS(SVG, markup.tag) : document.createElement(markup.tag);
  for (const [name, value] of markup.attributes) {
    if (attaches(name, value, inputs)) element.setAttribute(name, fill(value, inputs));
  }
  if (markup.tag === 'button') element.setAttribute('type', 'button');
  if (markup.image !== undefined) {
    const image = inputs.get(markup.image);
    if (typeof image === 'object') element.setAttribute('src', context.assetUrl(image.asset));
  }
  for (const child of markup.children) {
    const built = typeof child === 'string' ? fill(child, inputs) : build(child, inputs, context);
    if (built !== null && built !== '') element.append(built);
  }
  return element;
}

function drawExemption(element: Exemption, context: DrawContext): HTMLElement {
  const { host, shadow } = newHost(pieceSheet());
  shadow.append(...drawPieces(element.pieces, context.assetUrl));
  return host;
}

function placeholder(text: string): HTMLElement {
  const { host, shadow } = newHost(pieceSheet());
  const note = document.createElement('span');
  note.className = 'unreadable';
  note.textContent = text;
  shadow.append(note);
  return host;
}

/** 부품 안에 누를 수 있는 요소가 있으면 그것을 쓰고, 없거나 비활성이면 호스트가 버튼 노릇을 한다. */
function controlOf(host: HTMLElement, name: string): HTMLElement {
  const inner = host.shadowRoot?.querySelector<HTMLElement>('button, input, select');
  if (inner !== null && inner !== undefined && !inner.matches(':disabled')) return inner;
  host.tabIndex = 0;
  host.setAttribute('role', 'button');
  host.setAttribute('aria-label', name);
  return host;
}
