import type { Exemption, FlowElement, PartUse } from '../../../../domain/flow/flow';
import type { InputValue } from '../../../../domain/kit/kit';
import { filledInputs } from '../../../../domain/kit/kit';
import { canMarkHost } from '../../../../domain/look/allowed';
import type { MarkupElement } from '../../../../domain/look/markup';
import { fill, holds } from '../../../../domain/look/markup';
import type { Removal } from '../../../../domain/look/removal';
import { describeRemoval } from '../../../../domain/look/removal';
import { drawPieces, measurePaths } from './drawPieces';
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
}

/** 본문을 호스트 요소의 나무로 만든다. 아직 문서에 붙이지 않는다. */
export function drawBody(top: readonly FlowElement[], context: DrawContext): Drawn {
  const elements = new Map<HTMLElement, FlowElement>();
  const hosts = new Map<string, HTMLElement>();
  const draw = (element: FlowElement): HTMLElement | null => {
    if (element.hidden) return null;
    const host = element.type === 'part' ? drawPart(element, context, draw) : drawExemption(element, context);
    if (context.leads(element)) {
      host.dataset.leads = '';
      makePressable(host);
    }
    elements.set(host, element);
    hosts.set(element.el, host);
    return host;
  };
  return { roots: top.map(draw).filter((host) => host !== null), elements, hosts };
}

/** 경로의 크기는 문서에 붙은 뒤에야 잴 수 있다. */
export function finishDrawing(drawn: Drawn): void {
  measurePaths(
    [...drawn.elements].filter(([, element]) => element.type === 'exception').map(([host]) => host),
  );
}

/** 고른 요소와 예외, 댓글이 달린 요소에 표시를 붙이거나 뗀다. 표시의 모양은 sheets.ts에 있다. */
export function paintMarks(drawn: Drawn, marks: ReadonlyMap<string, readonly string[]>): void {
  for (const [el, host] of drawn.hosts) {
    const own = marks.get(el);
    if (own === undefined) delete host.dataset.mark;
    else host.dataset.mark = own.join(' ');
  }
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
  const inputs = filledInputs(prepared.part, use.inputs);
  const { host, shadow } = newHost(prepared.sheet);
  const refused = markHost(host, use, prepared, inputs);
  if (prepared.root === null) {
    shadow.append(notice(`그릴 수 없는 부품: ${prepared.part.name}`, prepared.removed));
    return host;
  }
  const root = build(prepared.root, inputs, context);
  if (root !== null) shadow.append(root);
  const removed = [...prepared.removed, ...refused];
  if (removed.length > 0) shadow.append(notice('일부를 걸러냄', removed));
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
): readonly Removal[] {
  if (use.state !== 'DEFAULT') host.setAttribute('state', use.state.toLowerCase());
  const refused: Removal[] = [];
  for (const input of prepared.part.inputs) {
    if (input.type !== 'CHOICE' && input.type !== 'FLAG') continue;
    const value = inputs.get(input.name);
    if (value === undefined || typeof value === 'object') continue;
    if (canMarkHost(input.name)) host.setAttribute(input.name, value === true ? '' : String(value));
    else refused.push({ what: 'hostAttribute', text: input.name });
  }
  return refused;
}

/** 거르기를 지난 모양으로만 새 노드를 만든다. 입력값은 글자와 속성 값으로만 들어간다. */
function build(
  markup: MarkupElement,
  inputs: ReadonlyMap<string, InputValue>,
  context: DrawContext,
): Element | null {
  if (!holds(markup.when, inputs)) return null;
  const element = markup.svg ? document.createElementNS(SVG, markup.tag) : document.createElement(markup.tag);
  for (const [name, value] of markup.attributes) element.setAttribute(name, fill(value, inputs));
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
  shadow.append(notice(text, []));
  return host;
}

function notice(text: string, removed: readonly Removal[]): HTMLElement {
  const note = document.createElement('span');
  note.className = 'flow-notice';
  note.setAttribute('role', 'note');
  note.textContent = text;
  if (removed.length > 0) note.title = removed.map(describeRemoval).join('\n');
  return note;
}

/** 부품 안에 이미 누를 수 있는 요소가 있으면 그대로 쓰고, 없으면 바깥 요소를 누를 수 있게 만든다. */
function makePressable(host: HTMLElement): void {
  const shadow = host.shadowRoot;
  if (shadow === null || shadow.querySelector('button, input, select, textarea') !== null) return;
  const target = shadow.querySelector<HTMLElement>('a') ?? shadow.firstElementChild;
  if (!(target instanceof HTMLElement)) return;
  target.tabIndex = 0;
  if (!target.hasAttribute('role')) target.setAttribute('role', target.localName === 'a' ? 'link' : 'button');
}
