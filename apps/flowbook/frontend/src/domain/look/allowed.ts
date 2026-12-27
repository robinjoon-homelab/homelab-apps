import source from '../../../../look/allowed.json';

/*
 * 허용 목록의 원본은 서버와 함께 읽는 look/allowed.json이다. 값의 뜻은 같은 폴더의 README.md에 있다.
 * 여기에는 목록을 옮겨 적지 않고 찾기 쉬운 모양으로만 바꾼다.
 */

type Rule = 'any' | 'keyword' | 'font' | 'color' | 'line' | 'shadow' | 'string';

const { tags, attributes, css } = source;

export const maxBytes = source.maxBytes;

export const allowedTags = { html: new Set(tags.html), svg: new Set(tags.svg) };

export const allowedAttributes = {
  common: new Set(attributes.common),
  commonPrefixes: attributes.commonPrefixes,
  html: new Set(attributes.html),
  boolean: new Set(attributes.boolean),
  svg: new Set(attributes.svg),
  svgColor: new Set(attributes.svgColor),
  byTag: new Map(Object.entries(attributes.byTag)),
  typeValues: new Set(attributes.typeValues),
};

const eventName = new RegExp(attributes.refusedOnHostPattern);

/**
 * 선택지와 참·거짓 입력값은 이름 그대로 호스트의 속성이 된다. `onclick`이나 `style` 같은 이름을 그대로 붙이면
 * 옵션 값이 코드나 스타일로 실행되므로 브라우저가 뜻을 아는 이름은 붙이지 않는다.
 */
export function canMarkHost(input: string): boolean {
  return (
    /^[a-z][a-z0-9-]*$/.test(input) &&
    !attributes.refusedOnHost.includes(input) &&
    !eventName.test(input) &&
    !attributes.refusedOnHostPrefixes.some((prefix) => input.startsWith(prefix))
  );
}

export const allowedSelectors = {
  pseudoClasses: new Set(css.selectors.pseudoClasses),
  nthPseudoClasses: new Set(css.selectors.nthPseudoClasses),
  selectorPseudoClasses: new Set(css.selectors.selectorPseudoClasses),
  pseudoElements: new Set(css.selectors.pseudoElements),
  slotted: css.selectors.slotted,
  attributeOperators: css.selectors.attributeOperators,
  combinators: new Set(css.selectors.combinators),
};

const { keyword, ...lists } = css.properties;

export const propertyRules: ReadonlyMap<string, Rule> = new Map([
  ...Object.entries(lists).flatMap(([rule, names]) => names.map((name) => [name, rule as Rule] as const)),
  ...Object.keys(keyword).map((name) => [name, 'keyword'] as const),
]);

export const propertyKeywords: ReadonlyMap<string, readonly string[]> = new Map(Object.entries(keyword));

/** 조건 없는 `:host`에 쓰면 부품이 늘 보이지 않는 값. 보이지 않는 부품으로 부품 수를 늘리지 못하게 한다. */
export const refusedOnBareHost: ReadonlyMap<string, readonly string[]> = new Map(
  Object.entries(css.refusedOnBareHost),
);

export const allowedValues = {
  colorKeywords: new Set(css.colorKeywords),
  lineKeywords: new Set(css.lineKeywords),
  functions: new Set(css.functions),
  units: new Set(css.units),
};

export const tokenFunctions: ReadonlySet<string> = new Set(source.tokenValues.functions);
