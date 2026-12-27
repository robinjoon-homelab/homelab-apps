import { allowedSelectors, allowedTags } from './allowed';

const attribute =
  /^\[\s*([a-z][a-z0-9-]*)\s*(?:([~^$*]?=)\s*("[^"\\<{}\n]*"|'[^'\\<{}\n]*'|[a-z0-9_-]+)\s*)?\]/i;
const nthFormula = /^\s*(?:odd|even|[+-]?\d*n(?:\s*[+-]\s*\d+)?|[+-]?\d+)\s*$/i;

/** 쉼표로 나눈 선택자 하나가 허용한 모양으로만 되어 있는지 본다. */
export function isAllowedSelector(selector: string): boolean {
  const compounds = splitCompounds(selector.trim());
  return compounds !== null && compounds.every((compound) => isCompound(compound, true));
}

/** 조건 없이 호스트 자신을 고르는 선택자. */
export function isBareHost(selector: string): boolean {
  return /^:host(?:\(\s*\*\s*\))?$/i.test(selector.trim());
}

/**
 * 결합자를 기준으로 나눈다. 공백은 다른 결합자가 곁에 없을 때만 결합자다. 따옴표와 괄호 안은 나누지 않는다.
 * 정규식으로 공백을 정리하면 긴 공백에서 시간이 제곱으로 늘어나므로 글자를 한 번만 훑는다.
 */
function splitCompounds(text: string): readonly string[] | null {
  const compounds: string[] = [];
  let depth = 0;
  let quote = '';
  let current = '';
  let gap: '' | ' ' | 'explicit' = '';
  for (const character of text) {
    const combinator = character.trim() === '' ? ' ' : character;
    if (quote === '' && depth === 0 && allowedSelectors.combinators.has(combinator)) {
      if (combinator === ' ') gap ||= ' ';
      else if (current === '' || gap === 'explicit') return null;
      else gap = 'explicit';
      continue;
    }
    if (gap !== '') {
      compounds.push(current);
      current = '';
      gap = '';
    }
    if (quote !== '') quote = character === quote ? '' : quote;
    else if (character === '"' || character === "'") quote = character;
    else if (character === '(' || character === '[') depth += 1;
    else if (character === ')' || character === ']') depth -= 1;
    current += character;
  }
  return depth === 0 && quote === '' && gap !== 'explicit' && current !== '' ? [...compounds, current] : null;
}

function isCompound(compound: string, withElement: boolean): boolean {
  let rest = compound;
  const tag = /^(?:\*|[a-z][a-z0-9]*)/i.exec(rest)?.[0];
  if (tag !== undefined) {
    if (tag !== '*' && !isTag(tag)) return false;
    rest = rest.slice(tag.length);
  }
  while (rest !== '') {
    const length = simpleSelector(rest, withElement);
    if (length === 0) return false;
    rest = rest.slice(length);
  }
  return true;
}

function isTag(tag: string): boolean {
  const name = tag.toLowerCase();
  return allowedTags.html.has(name) || allowedTags.svg.has(name);
}

/** 맨 앞의 단순 선택자 하나의 길이. 받을 수 없으면 0이다. */
function simpleSelector(rest: string, withElement: boolean): number {
  if (rest.startsWith('.')) return /^\.[a-z_][a-z0-9_-]*/i.exec(rest)?.[0].length ?? 0;
  if (rest.startsWith('[')) return attributeLength(rest);
  if (rest.startsWith('::')) return withElement ? pseudoElementLength(rest) : 0;
  return rest.startsWith(':') ? pseudoClassLength(rest) : 0;
}

function attributeLength(rest: string): number {
  const match = attribute.exec(rest);
  if (match === null) return 0;
  const operator = match[2];
  return operator === undefined || allowedSelectors.attributeOperators.includes(operator)
    ? match[0].length
    : 0;
}

/** 가상 요소는 선택자의 끝에만 온다. */
function pseudoElementLength(rest: string): number {
  if (rest === allowedSelectors.slotted) return rest.length;
  return allowedSelectors.pseudoElements.has(rest.slice(2).toLowerCase()) ? rest.length : 0;
}

function pseudoClassLength(rest: string): number {
  const name = /^:([a-z-]+)/i.exec(rest)?.[1];
  if (name === undefined) return 0;
  const lower = name.toLowerCase();
  const head = name.length + 1;
  if (rest[head] !== '(') return allowedSelectors.pseudoClasses.has(lower) ? head : 0;
  const end = closing(rest, head);
  if (end === -1) return 0;
  const inside = rest.slice(head + 1, end);
  const accepted = allowedSelectors.nthPseudoClasses.has(lower)
    ? nthFormula.test(inside)
    : allowedSelectors.selectorPseudoClasses.has(lower) &&
      inside.trim() !== '' &&
      isCompound(inside.trim(), false);
  return accepted ? end + 1 : 0;
}

function closing(text: string, open: number): number {
  let depth = 0;
  for (let index = open; index < text.length; index += 1) {
    if (text[index] === '(') depth += 1;
    if (text[index] === ')') depth -= 1;
    if (depth === 0) return index;
  }
  return -1;
}
