import { allowedValues, propertyKeywords, propertyRules, tokenFunctions } from './allowed';

/*
 * 값은 허용한 낱말로만 다시 쓴다. 중괄호, 세미콜론, 역슬래시, 주석의 시작과 끝, @, <는 어떤 낱말에도 들어가지 않으므로
 * 값에서 빠져나와 다른 규칙을 만들 수 없다.
 */

interface Word {
  readonly kind: 'string' | 'number' | 'hash' | 'word' | 'open' | 'close' | 'mark';
  readonly text: string;
}

const wordPattern =
  /\s*(?:(?<string>"[^"\\\n\r\f{}<]*"|'[^'\\\n\r\f{}<]*')|(?<number>[+-]?(?:\d+\.?\d*|\.\d+)(?:%|[a-z]+)?)|(?<hash>#[0-9a-f]{3,8}\b)|(?<open>[a-z-]*\()|(?<close>\))|(?<word>--[\p{L}\p{N}_-]+|-?[a-z][a-z0-9-]*)|(?<mark>[,+-]|\/(?!\*)|\*(?!\/)))/iuy;

function words(value: string): readonly Word[] | null {
  const found: Word[] = [];
  wordPattern.lastIndex = 0;
  const text = value.trim();
  while (wordPattern.lastIndex < text.length) {
    // 이름을 붙인 묶음 가운데 하나만 값이 있고 나머지는 비어 있다.
    const groups: Readonly<Record<string, string | undefined>> | undefined = wordPattern.exec(text)?.groups;
    if (groups === undefined) return null;
    for (const [kind, matched] of Object.entries(groups)) {
      if (matched !== undefined) found.push({ kind: kind as Word['kind'], text: matched });
    }
  }
  return found.length === 0 || !balanced(found) ? null : found;
}

function balanced(list: readonly Word[]): boolean {
  let depth = 0;
  for (const word of list) {
    if (word.kind === 'open') depth += 1;
    if (word.kind === 'close') depth -= 1;
    if (depth < 0) return false;
  }
  return depth === 0;
}

const tokenUse = /var\(\s*(--[\p{L}\p{N}_-]+)\s*\)/giu;
const TOKEN = '§';

export type ValueCheck = 'ok' | 'value' | { readonly unknownToken: string };

/** 토큰을 부르는 자리를 먼저 떼어 낸다. 남은 `var(`는 대체값을 쓴 것이라 받지 않는다. */
function splitTokens(value: string): { readonly rest: string; readonly tokens: readonly string[] } {
  const tokens: string[] = [];
  const rest = value.replace(tokenUse, (_, name: string) => {
    tokens.push(name.slice(2));
    return TOKEN;
  });
  return { rest, tokens };
}

export function checkValue(property: string, value: string, tokenNames: ReadonlySet<string>): ValueCheck {
  if (value.includes(TOKEN)) return 'value';
  const { rest, tokens } = splitTokens(value.trim());
  const unknownToken = tokens.find((name) => !tokenNames.has(name));
  if (!accepts(property, rest)) return 'value';
  return unknownToken === undefined ? 'ok' : { unknownToken };
}

function accepts(property: string, rest: string): boolean {
  switch (propertyRules.get(property)) {
    case 'any':
      return anyValue(rest);
    case 'keyword':
      return propertyKeywords.get(property)?.includes(rest.toLowerCase()) === true;
    case 'font':
      return rest === TOKEN || rest.toLowerCase() === 'inherit';
    case 'color':
      return rest.split(/\s+/).every(isColor);
    case 'line':
      return rest.split(/\s+/).every((part) => isColor(part) || isLine(part));
    case 'shadow':
      return rest === TOKEN || rest.toLowerCase() === 'none';
    case 'string':
      return words(rest)?.every((word) => word.kind === 'string') === true;
    case undefined:
      return false;
  }
}

/** SVG의 fill과 stroke 속성. 스타일의 색과 같고 none을 더 받는다. */
export function checkPaint(value: string, tokenNames: ReadonlySet<string>): ValueCheck {
  return value.trim() === 'none' ? 'ok' : checkValue('fill', value, tokenNames);
}

function isColor(part: string): boolean {
  return part === TOKEN || allowedValues.colorKeywords.has(part.toLowerCase());
}

function isLine(part: string): boolean {
  if (allowedValues.lineKeywords.has(part.toLowerCase())) return true;
  const [word, ...more] = words(part) ?? [];
  if (more.length > 0 || word?.kind !== 'number' || !hasAllowedUnit(word.text)) return false;
  return Number.parseFloat(word.text) === 0 || /[a-z%]$/i.test(word.text);
}

function anyValue(rest: string): boolean {
  const list = words(rest.replaceAll(TOKEN, ' 0 '));
  return (
    list?.every((word) => {
      if (word.kind === 'number') return hasAllowedUnit(word.text);
      if (word.kind === 'open') return allowedFunction(word.text, allowedValues.functions);
      return word.kind !== 'hash' && word.kind !== 'string' && !word.text.startsWith('--');
    }) === true
  );
}

function allowedFunction(opening: string, functions: ReadonlySet<string>): boolean {
  const name = opening.slice(0, -1).toLowerCase();
  return name === '' || (name !== 'var' && functions.has(name));
}

function hasAllowedUnit(number: string): boolean {
  const unit = /[a-z%]+$/i.exec(number)?.[0].toLowerCase();
  return unit === undefined || allowedValues.units.has(unit);
}

const customName = /^[\p{L}\p{N}_-]+$/u;

/** 토큰은 CSS 변수가 되므로 이름과 값을 모두 본다. 외부 주소를 부르는 함수는 목록에 없다. */
export function isUsableToken(name: string, value: string): boolean {
  if (!customName.test(name)) return false;
  return (
    words(value)?.every((word) => word.kind !== 'open' || allowedFunction(word.text, tokenFunctions)) === true
  );
}

/** 숫자는 `0`, `0.0`, `0%`를 같은 값으로 본다. */
export function sameValue(value: string, refused: string): boolean {
  if (value.toLowerCase() === refused) return true;
  return /^[+-]?[\d.]+%?$/.test(value) && Number.parseFloat(value) === Number(refused);
}
