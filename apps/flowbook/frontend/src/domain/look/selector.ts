import { allowedSelectors, allowedTags } from './allowed';

const attribute =
  /^\[\s*([a-z][a-z0-9-]*)\s*(?:([~^$*]?=)\s*("[^"\\<{}\n]*"|'[^'\\<{}\n]*'|[a-z0-9_-]+)\s*)?\]/i;
const nthFormula = /^\s*(?:odd|even|[+-]?\d*n(?:\s*[+-]\s*\d+)?|[+-]?\d+)\s*$/i;

/** 쉼표로 나눈 선택자 하나가 허용한 모양으로만 되어 있는지 본다. */
export function isAllowedSelector(selector: string): boolean {
  const text = selector.trim();
  if (text === '') return false;
  // `>`나 `+`를 뺀 결합자는 공백이다. 결합자 앞뒤의 공백을 먼저 없애면 나머지 공백이 모두 자손 결합자가 된다.
  const compounds = splitCompounds(
    text.replace(/\s*([>+~])\s*(?![^[]*\])/g, '$1').replace(/\s+(?![^[(]*[\])])/g, ' '),
  );
  return compounds !== null && compounds.every((compound) => isCompound(compound, true));
}

function splitCompounds(text: string): readonly string[] | null {
  const compounds: string[] = [];
  let depth = 0;
  let current = '';
  for (const character of text) {
    if (character === '(' || character === '[') depth += 1;
    if (character === ')' || character === ']') depth -= 1;
    if (depth === 0 && allowedSelectors.combinators.has(character)) {
      compounds.push(current);
      current = '';
    } else {
      current += character;
    }
  }
  compounds.push(current);
  return depth === 0 && compounds.every((compound) => compound !== '') ? compounds : null;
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
