/** 부품이 맡는 일. 이름은 서버의 `Role`과 같다. */
export type Role =
  | 'ACTION'
  | 'LINK'
  | 'INPUT'
  | 'CHOICE'
  | 'NAVIGATION'
  | 'HEADING'
  | 'BODY'
  | 'MEDIA'
  | 'LIST'
  | 'TABLE'
  | 'FORM'
  | 'DIALOG'
  | 'ALERT'
  | 'CHART'
  | 'GROUP'
  | 'LAYOUT';

export type PartState = 'DEFAULT' | 'DISABLED' | 'ERROR' | 'BUSY' | 'SELECTED';

export interface ImageRef {
  readonly asset: string;
}

export type InputValue = string | boolean | ImageRef;

export type InputType = 'TEXT' | 'FLAG' | 'CHOICE' | 'IMAGE';

export interface PartInput {
  readonly name: string;
  readonly type: InputType;
  readonly options: readonly string[];
  readonly required: boolean;
  readonly default?: InputValue;
}

export interface PartSlot {
  readonly name: string;
  readonly accepts: readonly string[];
}

/** 에이전트가 쓴 모양이다. 그리기 전에 반드시 `look`의 거르기를 거친다. */
export interface Look {
  readonly html: string;
  readonly css: string;
}

export interface Part {
  readonly id: string;
  readonly name: string;
  readonly role: string;
  readonly whenToUse: string;
  readonly whenNotToUse: string;
  readonly states: readonly PartState[];
  readonly inputs: readonly PartInput[];
  readonly slots: readonly PartSlot[];
  readonly look?: Look;
}

export type TokenKind = 'COLOR' | 'TEXT' | 'SPACE' | 'RADIUS' | 'SHADOW';

export interface Token {
  readonly name: string;
  readonly kind: string;
  readonly value: string;
  readonly usage: string;
}

export interface Author {
  readonly login: string;
  /** 있으면 에이전트가 한 일이다. */
  readonly client?: string;
}

export interface Release {
  readonly version: number;
  readonly at: string;
  readonly by?: Author;
}

export type KitVersion = number | 'draft';

export interface Kit {
  /** 초안에는 번호가 없다. */
  readonly version: KitVersion;
  readonly releases: readonly Release[];
  readonly tokens: readonly Token[];
  readonly parts: readonly Part[];
}

export function partOf(kit: Pick<Kit, 'parts'> | undefined, id: string): Part | undefined {
  return kit?.parts.find((part) => part.id === id);
}

/** 화면에 적은 값에 기본값을 채운다. 비워 둔 글자는 없는 값으로 본다. */
export function filledInputs(
  part: Part,
  given: Readonly<Record<string, InputValue>>,
): ReadonlyMap<string, InputValue> {
  const filled = new Map<string, InputValue>();
  for (const input of part.inputs) {
    const value = Object.hasOwn(given, input.name) ? given[input.name] : input.default;
    if (value !== undefined && value !== '' && value !== false) filled.set(input.name, value);
  }
  return filled;
}
