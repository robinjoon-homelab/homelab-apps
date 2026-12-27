import { maxBytes, propertyRules, refusedOnBareHost } from './allowed';
import type { Removal } from './removal';
import { byteLength } from './removal';
import { isAllowedSelector, isBareHost } from './selector';
import { checkValue, sameValue } from './value';

export interface FilteredCss {
  /** 허용한 선택자와 선언만으로 다시 쓴 스타일. */
  readonly css: string;
  readonly removed: readonly Removal[];
}

/** 에이전트가 쓴 CSS에서 허용한 규칙만 골라 새로 쓴다. 이상한 부분을 고쳐 쓰지 않고 통째로 뺀다. */
export function filterCss(css: string, tokenNames: ReadonlySet<string>): FilteredCss {
  if (byteLength(css) > maxBytes.css) return { css: '', removed: [{ what: 'size', text: 'CSS' }] };
  const removed: Removal[] = [];
  const rules: string[] = [];
  const text = withoutComments(css, removed);
  let position = 0;
  while (position < text.length) {
    const start = position;
    const open = find(text, position, '{;');
    if (open === -1) {
      const rest = text.slice(position).trim();
      if (rest !== '') removed.push({ what: 'brokenCss', text: rest });
      break;
    }
    const prelude = text.slice(start, open).trim();
    if (text[open] === ';') {
      removed.push({ what: prelude.startsWith('@') ? 'atRule' : 'brokenCss', text: prelude });
      position = open + 1;
      continue;
    }
    const close = blockEnd(text, open);
    if (close === -1) {
      removed.push({ what: 'brokenCss', text: text.slice(start) });
      break;
    }
    const rule = readRule(prelude, text.slice(open + 1, close), tokenNames, removed);
    if (rule !== null) rules.push(rule);
    position = close + 1;
  }
  return { css: rules.join('\n'), removed };
}

function readRule(
  prelude: string,
  block: string,
  tokenNames: ReadonlySet<string>,
  removed: Removal[],
): string | null {
  if (prelude.startsWith('@')) {
    removed.push({ what: 'atRule', text: prelude });
    return null;
  }
  if (block.includes('{')) {
    removed.push({ what: 'nestedRule', text: prelude });
    return null;
  }
  const selectors = split(prelude, ',').map((selector) => selector.trim());
  const refused = selectors.find((selector) => !isAllowedSelector(selector));
  if (refused !== undefined) {
    removed.push({ what: 'selector', text: prelude });
    return null;
  }
  const declarations = split(block, ';')
    .filter((declaration) => declaration.trim() !== '')
    .map((declaration) => readDeclaration(declaration, tokenNames, removed, selectors.some(isBareHost)))
    .filter((declaration) => declaration !== null);
  return declarations.length === 0 ? null : `${selectors.join(', ')} { ${declarations.join('; ')} }`;
}

function readDeclaration(
  declaration: string,
  tokenNames: ReadonlySet<string>,
  removed: Removal[],
  bareHost: boolean,
): string | null {
  const colon = declaration.indexOf(':');
  const property = declaration.slice(0, Math.max(colon, 0)).trim().toLowerCase();
  if (colon === -1 || !propertyRules.has(property)) {
    removed.push({ what: 'property', text: colon === -1 ? declaration : property });
    return null;
  }
  const value = declaration.slice(colon + 1).trim();
  if (bareHost && refusedOnBareHost.get(property)?.some((refused) => sameValue(value, refused)) === true) {
    removed.push({ what: 'hiddenHost', text: `${property}: ${value}` });
    return null;
  }
  const verdict = checkValue(property, value, tokenNames);
  if (verdict === 'ok') return `${property}: ${value}`;
  removed.push(
    verdict === 'value'
      ? { what: 'value', text: `${property}: ${value}` }
      : { what: 'token', text: verdict.unknownToken },
  );
  return null;
}

/** 닫지 않은 주석은 브라우저가 끝까지 주석으로 읽는다. 그 뒤를 모두 버리고 알린다. */
function withoutComments(css: string, removed: Removal[]): string {
  let text = '';
  let quote = '';
  for (let index = 0; index < css.length; index += 1) {
    const character = css.charAt(index);
    if (quote === '' && character === '/' && css[index + 1] === '*') {
      const end = css.indexOf('*/', index + 2);
      if (end === -1) {
        removed.push({ what: 'brokenCss', text: css.slice(index) });
        return text;
      }
      text += ' ';
      index = end + 1;
      continue;
    }
    if (quote !== '') quote = character === quote ? '' : quote;
    else if (character === '"' || character === "'") quote = character;
    text += character;
  }
  return text;
}

/** 따옴표 밖에서 처음 나오는 문자의 자리. */
function find(text: string, from: number, targets: string): number {
  let quote = '';
  for (let index = from; index < text.length; index += 1) {
    const character = text.charAt(index);
    if (quote !== '') {
      if (character === quote) quote = '';
    } else if (character === '"' || character === "'") {
      quote = character;
    } else if (targets.includes(character)) {
      return index;
    }
  }
  return -1;
}

function blockEnd(text: string, open: number): number {
  let depth = 0;
  for (let index = open; index !== -1; index = find(text, index + 1, '{}')) {
    depth += text[index] === '{' ? 1 : -1;
    if (depth === 0) return index;
  }
  return -1;
}

/** 따옴표와 괄호 밖의 구분자로만 나눈다. */
function split(text: string, separator: string): readonly string[] {
  const parts: string[] = [];
  let quote = '';
  let depth = 0;
  let current = '';
  for (const character of text) {
    if (quote !== '') {
      if (character === quote) quote = '';
    } else if (character === '"' || character === "'") {
      quote = character;
    } else if (character === '(' || character === '[') {
      depth += 1;
    } else if (character === ')' || character === ']') {
      depth -= 1;
    } else if (character === separator && depth === 0) {
      parts.push(current);
      current = '';
      continue;
    }
    current += character;
  }
  return [...parts, current];
}
