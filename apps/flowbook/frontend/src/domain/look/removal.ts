/** 거르기가 뺀 것 하나. 부품 자리와 디자인 시스템 화면에서 사람에게 알린다. */
export interface Removal {
  readonly what:
    | 'tag'
    | 'attribute'
    | 'attributeValue'
    | 'inputName'
    | 'hostAttribute'
    | 'root'
    | 'size'
    | 'atRule'
    | 'nestedRule'
    | 'selector'
    | 'property'
    | 'value'
    | 'token'
    | 'hiddenHost'
    | 'brokenCss';
  /** 에이전트가 쓴 원문. 글자로만 보여 준다. */
  readonly text: string;
}

const labels: Readonly<Record<Removal['what'], string>> = {
  tag: '쓸 수 없는 태그',
  attribute: '쓸 수 없는 속성',
  attributeValue: '쓸 수 없는 속성 값',
  inputName: '부품에 없는 입력값',
  hostAttribute: 'CSS에서 고를 수 없는 입력값 이름',
  root: '바깥 요소가 하나가 아님',
  size: '크기 한도를 넘음',
  atRule: '쓸 수 없는 @규칙',
  nestedRule: '겹쳐 쓴 규칙',
  selector: '쓸 수 없는 선택자',
  property: '쓸 수 없는 스타일 속성',
  value: '쓸 수 없는 스타일 값',
  token: '디자인 시스템에 없는 토큰',
  hiddenHost: '부품을 늘 숨기는 스타일',
  brokenCss: '읽을 수 없는 스타일',
};

export function describeRemoval(removal: Removal): string {
  const text = removal.text.replace(/\s+/g, ' ').trim();
  const shown = text.length > 80 ? `${text.slice(0, 80)}…` : text;
  return shown === '' ? labels[removal.what] : `${labels[removal.what]}: ${shown}`;
}

export function byteLength(text: string): number {
  let bytes = 0;
  for (const character of text) {
    const code = character.codePointAt(0) ?? 0;
    bytes += code < 0x80 ? 1 : code < 0x800 ? 2 : code < 0x10000 ? 3 : 4;
  }
  return bytes;
}
