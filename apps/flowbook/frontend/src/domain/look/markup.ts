import type { InputValue, Part } from '../kit/kit';
import { allowedAttributes, allowedTags, canMarkHost } from './allowed';
import type { Removal } from './removal';
import { checkPaint } from './value';

/** 브라우저의 해석기가 읽은 요소. 실제 문서에 붙지 않은 상태로만 온다. */
export interface ParsedElement {
  readonly tag: string;
  readonly svg: boolean;
  readonly attributes: readonly (readonly [name: string, value: string])[];
  readonly children: readonly (ParsedElement | string)[];
}

interface When {
  readonly input: string;
  readonly equals?: string;
}

/** 허용한 것만 남긴 부품 모양. 이 값으로만 DOM을 만든다. */
export interface MarkupElement {
  readonly tag: string;
  readonly svg: boolean;
  readonly attributes: readonly (readonly [name: string, value: string])[];
  readonly children: readonly (MarkupElement | string)[];
  readonly when?: When;
  /** `img`에만 있다. 그림을 줄 이미지 입력값의 이름이다. */
  readonly image?: string;
}

export interface FilteredMarkup {
  readonly root: MarkupElement | null;
  readonly removed: readonly Removal[];
}

// 공백은 찾은 뒤에 뗀다. 식 안에서 떼면 공백만 길게 적은 HTML을 읽는 시간이 길이의 세제곱으로 늘어난다.
const placeholder = /\{\{([^{}]*)\}\}/g;

export function filterMarkup(
  roots: readonly (ParsedElement | string)[],
  part: Pick<Part, 'inputs'>,
  tokenNames: ReadonlySet<string>,
): FilteredMarkup {
  const filter = new MarkupFilter(part, tokenNames);
  const kept = roots.filter((node) => typeof node !== 'string' || node.trim() !== '');
  const [root, ...others] = kept;
  if (root === undefined || typeof root === 'string' || others.length > 0) {
    return { root: null, removed: [{ what: 'root', text: '' }] };
  }
  return { root: filter.element(root), removed: [...filter.removed, ...unmarkable(part)] };
}

/** 이름 때문에 호스트 속성으로 붙이지 못하는 선택지와 참·거짓 입력값. */
function unmarkable(part: Pick<Part, 'inputs'>): readonly Removal[] {
  return part.inputs
    .filter((input) => (input.type === 'CHOICE' || input.type === 'FLAG') && !canMarkHost(input.name))
    .map((input) => ({ what: 'hostAttribute', text: input.name }));
}

class MarkupFilter {
  readonly removed: Removal[] = [];
  private readonly inputs: ReadonlyMap<string, string>;

  constructor(
    part: Pick<Part, 'inputs'>,
    private readonly tokenNames: ReadonlySet<string>,
  ) {
    this.inputs = new Map(part.inputs.map((input) => [input.name, input.type]));
  }

  element(source: ParsedElement): MarkupElement | null {
    const allowed = source.svg ? allowedTags.svg : allowedTags.html;
    if (!allowed.has(source.tag)) {
      this.removed.push({ what: 'tag', text: source.tag });
      return null;
    }
    const attributes: (readonly [string, string])[] = [];
    let when: When | undefined;
    let image: string | undefined;
    for (const [name, value] of source.attributes) {
      if (!this.allowsAttribute(source, name)) {
        this.removed.push({ what: 'attribute', text: `${source.tag} ${name}` });
      } else if (name === 'data-when') {
        when = this.condition(value);
      } else if (name === 'src') {
        image = this.imageInput(value);
      } else if (this.allowsValue(source, name, value)) {
        this.checkInputs(value);
        attributes.push([name, value]);
      }
    }
    const children = source.children
      .map((child) => (typeof child === 'string' ? this.text(child) : this.element(child)))
      .filter((child) => child !== null);
    return {
      tag: source.tag,
      svg: source.svg,
      attributes,
      children,
      ...(when === undefined ? {} : { when }),
      ...(image === undefined ? {} : { image }),
    };
  }

  private allowsAttribute(source: ParsedElement, name: string): boolean {
    if (allowedAttributes.common.has(name)) return true;
    if (allowedAttributes.commonPrefixes.some((prefix) => name.startsWith(prefix))) return true;
    if (source.svg) return allowedAttributes.svg.has(name) || allowedAttributes.svgColor.has(name);
    return (
      allowedAttributes.html.has(name) || allowedAttributes.byTag.get(source.tag)?.includes(name) === true
    );
  }

  private allowsValue(source: ParsedElement, name: string, value: string): boolean {
    const refused = source.svg
      ? allowedAttributes.svgColor.has(name)
        ? checkPaint(value, this.tokenNames) !== 'ok'
        : allowedAttributes.svg.has(name) && !/^[\w\s.,()+%-]*$/.test(value)
      : name === 'type' && !allowedAttributes.typeValues.has(value.toLowerCase());
    if (refused) this.removed.push({ what: 'attributeValue', text: `${name}="${value}"` });
    return !refused;
  }

  private text(value: string): string {
    this.checkInputs(value);
    return value;
  }

  private checkInputs(value: string): void {
    for (const [, name = ''] of value.matchAll(placeholder)) this.checkInput(name.trim());
  }

  private checkInput(name: string): void {
    if (!this.inputs.has(name)) this.removed.push({ what: 'inputName', text: name });
  }

  private condition(value: string): When {
    const equals = value.indexOf('=');
    const input = (equals === -1 ? value : value.slice(0, equals)).trim();
    this.checkInput(input);
    return equals === -1 ? { input } : { input, equals: value.slice(equals + 1).trim() };
  }

  private imageInput(value: string): string | undefined {
    const name = /^\{\{([^{}]*)\}\}$/.exec(value.trim())?.[1]?.trim();
    if (name !== undefined && this.inputs.get(name) === 'IMAGE') return name;
    this.removed.push({ what: 'attributeValue', text: `src="${value}"` });
    return undefined;
  }
}

function plain(value: InputValue | undefined): string {
  if (value === undefined || value === false) return '';
  return typeof value === 'object' ? value.asset : String(value);
}

/** `{{이름}}`을 입력값으로 바꾼다. 바꾼 결과는 글자나 속성 값으로만 쓰고 다시 해석하지 않는다. */
export function fill(text: string, inputs: ReadonlyMap<string, InputValue>): string {
  return text.replace(placeholder, (_, name: string) => plain(inputs.get(name.trim())));
}

/** `disabled="{{off}}"`처럼 입력값을 넣은 참·거짓 속성은 값이 있을 때만 붙인다. 빈 속성으로 붙이면 늘 켜진다. */
export function attaches(name: string, value: string, inputs: ReadonlyMap<string, InputValue>): boolean {
  if (!allowedAttributes.boolean.has(name) || !value.includes('{{')) return true;
  return fill(value, inputs).trim() !== '';
}

/** 꺼진 참·거짓 입력값은 값이 없는 것과 같다. `이름=false`는 둘 다일 때 남긴다. */
export function holds(when: When | undefined, inputs: ReadonlyMap<string, InputValue>): boolean {
  if (when === undefined) return true;
  const value = inputs.get(when.input);
  if (when.equals === undefined) return value !== undefined;
  return plain(value) === when.equals || (when.equals === 'false' && value === undefined);
}
