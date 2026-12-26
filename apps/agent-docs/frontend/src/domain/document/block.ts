import { equalDesignValues, type FlowDesignBlock } from './designBlock';

export type { FlowDesignBlock } from './designBlock';

/**
 * The body of a screen flow is a flat ordered list of blocks. A legacy flow holds one settings block, then each screen
 * followed by its elements; a v4 flow holds design blocks.
 */
export type Block = FlowSettingsBlock | FlowScreenBlock | FlowElementBlock | FlowDesignBlock;

/** Server responses carry an 8-hex content hash per block. */
export type StoredBlock = Block & { readonly hash: string };

const ID_ALPHABET = 'abcdefghijklmnopqrstuvwxyz0123456789';

/**
 * New ids are 10 chars of [a-z0-9]. Randomness is passed in so the domain stays free of platform APIs.
 * `randomByte` must return integers in 0..255.
 */
export function newBlockId(randomByte: () => number): string {
  let id = '';
  while (id.length < 10) {
    const byte = randomByte();
    // 252 is the largest multiple of 36 below 256; rejecting the rest keeps the alphabet uniform.
    if (byte < 252) id += ID_ALPHABET[byte % 36] ?? '';
  }
  return id;
}

export function withoutHash(block: Block | StoredBlock): Block {
  if (!('hash' in block)) return block;
  const copy: Record<string, unknown> = { ...block };
  delete copy.hash;
  return copy as Block;
}

function sameArray<T>(a: readonly T[], b: readonly T[], same: (x: T, y: T) => boolean): boolean {
  return a.length === b.length && a.every((item, index) => same(item, b[index] as T));
}

/** Structural equality ignoring the server hash. */
export function blocksEqual(a: Block, b: Block): boolean {
  if (a.type === 'flowDesign' && b.type === 'flowDesign')
    return a.id === b.id && equalDesignValues(a.design, b.design);
  if (a.type === 'flowElement' && b.type === 'flowElement') {
    const { actions: aa, states: as, items: ai, ...left } = withoutHash(a) as FlowElementBlock;
    const { actions: ba, states: bs, items: bi, ...right } = withoutHash(b) as FlowElementBlock;
    return (
      Object.keys(left).every((key) => left[key as keyof typeof left] === right[key as keyof typeof right]) &&
      sameArray(aa, ba, (x, y) => x.when === y.when && x.to === y.to && x.mode === y.mode) &&
      sameArray(as, bs, (x, y) => x === y) &&
      (ai === null || bi === null ? ai === bi : sameArray(ai, bi, (x, y) => x === y))
    );
  }
  const left = withoutHash(a) as Record<string, unknown>;
  const right = withoutHash(b) as Record<string, unknown>;
  const keys = new Set([...Object.keys(left), ...Object.keys(right)]);
  return [...keys].every((key) => left[key] === right[key]);
}

export type FlowFrame = 'phone' | 'phoneSmall' | 'tabletP' | 'tabletL' | 'laptop' | 'desktop' | 'modal';
export type FlowSettingsBlock = {
  readonly id: string;
  readonly type: 'flowSettings';
  readonly frame: FlowFrame;
  readonly idPrefix: string;
  readonly nextScreen: number;
};
export type FlowScreenBlock = {
  readonly id: string;
  readonly type: 'flowScreen';
  readonly screenId: string;
  readonly name: string;
  readonly entry: string;
  /** `note` is a text page: the description is shown as wide text and the screen holds no elements. */
  readonly frame: FlowFrame | 'custom' | 'note' | null;
  readonly frameW: number | null;
  readonly frameH: number | null;
  readonly desc: string;
};
export type FlowKind =
  | 'title'
  | 'text'
  | 'field'
  | 'select'
  | 'area'
  | 'button'
  | 'link'
  | 'list'
  | 'option'
  | 'notice'
  | 'path'
  | 'bar'
  | 'crumb'
  | 'block'
  | 'box'
  | 'image';
export type FlowAction = {
  readonly when: string;
  readonly to: string | null;
  readonly mode: 'same' | 'page' | 'sheet' | 'sheetClose' | 'popup' | 'newWindow' | 'error';
};
export type FlowElementBlock = {
  readonly id: string;
  readonly type: 'flowElement';
  readonly kind: FlowKind;
  readonly label: string;
  readonly value: string;
  readonly items: readonly string[] | null;
  readonly date: string | null;
  readonly look: string | null;
  readonly x: number;
  readonly y: number;
  readonly w: number;
  readonly h: number;
  readonly pinned: boolean;
  readonly group: string | null;
  readonly annotated: boolean;
  readonly desc: string;
  readonly actions: readonly FlowAction[];
  readonly states: readonly string[];
};
