import type { Block } from '../document/block';
import { isDesignObject, type DesignJson, type DesignObject } from '../document/designBlock';
import { fieldLabel, valueLabel, wordFor } from './historyLabels';
import { asObjects, asText } from './designValue';
import { isLayerNode, layerName } from './historyLayerName';

/** Resolves the ids of one revision to the words its reader saw at that time. */
export type HistoryNames = {
  /** The code of the screen a block is, or belongs to. */
  readonly screenCode: (block: Block) => string;
  /** The words for the design id of a block, or the code of a legacy screen. */
  readonly reference: (id: string) => string | undefined;
  readonly design: (id: string) => DesignObject | undefined;
  readonly layer: (owner: string, id: string) => DesignObject | undefined;
  readonly input: (component: string, prop: string) => string;
  /** The elements that follow a legacy screen, in drawing order. */
  readonly elements: (screen: string) => readonly { readonly id: string; readonly name: string }[];
};

const REFERENCES = ['screen', 'state', 'component', 'to'];
const EMPTY = '(비어 있음)';

function has(value: DesignObject, ...keys: readonly string[]): boolean {
  return Object.keys(value).length === keys.length && keys.every((key) => Object.hasOwn(value, key));
}

/** The words for a layer address, starting with the instances and list entries that lead to the layer. */
function addressName(names: HistoryNames, address: DesignObject): string {
  const name = (owner: DesignJson | undefined, id: DesignJson | undefined) => {
    const node = names.layer(asText(owner) ?? '', asText(id) ?? '');
    return node === undefined ? (asText(id) ?? '') : layerName(node);
  };
  const via = asObjects(address.via).map((hop) => asText(hop.itemKey) ?? name(hop.owner, hop.instance));
  return [...via, name(address.owner, address.node)].join(' › ');
}

/** Text of an object that stands for one value, such as a token reference. Other objects are compared field by field. */
export function singleValueText(
  value: DesignObject,
  path: readonly string[],
  names: HistoryNames,
): string | undefined {
  if (typeof value.unresolvedName === 'string') return `찾지 못한 이름 ${value.unresolvedName}`;
  if (has(value, 'token')) return `토큰 ${valueText(value.token, ['token'], names)}`;
  if (has(value, 'prop')) return `속성 ${valueText(value.prop, ['prop'], names)}`;
  if (has(value, 'repeat', 'field')) return `반복 항목의 ${valueText(value.field, ['field'], names)}`;
  if (has(value, 'percent')) return `${valueText(value.percent, ['percent'], names)}%`;
  if (typeof value.owner === 'string' && typeof value.node === 'string') return addressName(names, value);
  if (path.at(-2) === 'size' && typeof value.mode === 'string') return sizeText(value, value.mode, names);
  return undefined;
}

function sizeText(value: DesignObject, mode: string, names: HistoryNames): string {
  const base: Record<string, string> = {
    fixed: `고정 ${valueText(value.px, ['px'], names)}px`,
    percent: `부모 비율 ${valueText(value.percent, ['percent'], names)}%`,
    fill: '영역 채우기',
    hug: '내용에 맞춤',
  };
  const limits = ['min', 'max'].flatMap((key) =>
    value[key] === undefined ? [] : [`${fieldLabel([key])} ${valueText(value[key], [key], names)}`],
  );
  return [wordFor(base, mode) ?? mode, ...limits].join(', ');
}

/** Readable text of a stored value. Field names become words where we have them and stay as stored otherwise. */
export function valueText(
  value: DesignJson | undefined,
  path: readonly string[],
  names: HistoryNames,
  nested = false,
): string {
  if (value === undefined || value === null) return '없음';
  if (typeof value === 'boolean') return value ? '예' : '아니요';
  if (typeof value === 'number') return String(value);
  if (typeof value === 'string') {
    if (value === '') return EMPTY;
    const reference = REFERENCES.includes(path.at(-1) ?? '') ? names.reference(value) : undefined;
    return valueLabel(path, value) ?? reference ?? value;
  }
  if (!isDesignObject(value)) {
    const items = value.map((item) => valueText(item, path, names, true));
    return items.length === 0 ? EMPTY : items.join(value.some(isDesignObject) && !nested ? '\n' : ', ');
  }
  if (isLayerNode(value))
    return `${valueLabel(['kind'], asText(value.kind) ?? '') ?? ''} ${layerName(value)}`;
  const single = singleValueText(value, path, names);
  if (single !== undefined) return single;
  const keys = Object.keys(value).filter((key) => key !== 'id' || Object.keys(value).length === 1);
  if (keys.length === 0) return EMPTY;
  return keys
    .map((key) => {
      const text = valueText(value[key], [...path, key], names, true);
      const grouped = typeof value[key] === 'object' && text.includes(': ');
      return `${fieldLabel([...path, key])}: ${grouped ? `(${text})` : text}`;
    })
    .join(', ');
}
