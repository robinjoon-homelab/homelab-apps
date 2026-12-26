import {
  equalDesignValues,
  isDesignObject,
  type DesignJson,
  type DesignObject,
} from '../document/designBlock';
import { asObject, asObjects, asText } from './designValue';
import { fieldLabel, inheritedLabel, NODE_KINDS, wordFor } from './historyLabels';
import { blockLayers, LAYER_FIELDS, layerName, type HistoryLayer } from './historyLayers';
import { addressName, type HistoryNames } from './historyNames';
import { singleValueText, valueText } from './historyValue';

export type HistoryChange = {
  /** The layer that changed, or an empty string for a field of the block itself. */
  readonly layer: string;
  readonly field: string;
  readonly before: string;
  readonly after: string;
};

/** `path` holds the stored field names and decides how a value reads; `labels` is what the reader sees. */
type Place = {
  readonly layer: string;
  readonly path: readonly string[];
  readonly labels: readonly string[];
  /** What a missing value means here, such as a state that keeps what its screen shows. */
  readonly missing?: string;
};
type Rows = readonly DesignObject[];

const LEADING_FIELDS = ['kind', 'code', 'name', 'entry', 'description', 'text'];
const OPERATIONS: Record<string, string> = {
  detailSet: '세부 값',
  detailMask: '세부 값 지움',
  detailInsert: '세부 항목 추가',
  detailRemove: '세부 항목 삭제',
  detailMove: '세부 항목 순서',
  itemSet: '목록 항목 값',
  itemInsert: '목록 항목 추가',
  itemRemove: '목록 항목 삭제',
  itemMove: '목록 항목 순서',
};
/** The fields of a change that say what it edits. The rest is the edit itself. */
const CHANGE_IDENTITY = [
  'op',
  'target',
  'path',
  'prop',
  'run',
  'field',
  'itemKey',
  'parts',
  'within',
  'parents',
];

function isRows(value: DesignJson | undefined): value is Rows {
  return Array.isArray(value) && value.every(isDesignObject);
}

function without(value: DesignObject, keys: readonly string[]): DesignObject {
  return Object.fromEntries(Object.entries(value).filter(([key]) => !keys.includes(key)));
}

/** Keys that follow a row through reordering, or undefined when the rows can only be told apart by position. */
function rowKeys(rows: Rows): string[] | undefined {
  const keys = rows.flatMap((row) => asText(row.id) ?? asText(row.itemKey) ?? []);
  return new Set(keys).size === rows.length ? keys : undefined;
}

/** Gives every entry its own key, numbering the ones that would collide. */
function keyed<T>(items: readonly T[], keyOf: (item: T) => string): Map<string, T> {
  const result = new Map<string, T>();
  for (const item of items) {
    const base = keyOf(item);
    let key = base;
    for (let copy = 2; result.has(key); copy++) key = `${base}#${copy}`;
    result.set(key, item);
  }
  return result;
}

function sourceText(value: DesignJson | undefined): string | undefined {
  return value === undefined ? undefined : JSON.stringify(value);
}

function changeKey(change: DesignObject): string {
  const inserted = change.op === 'insert' ? (asObject(change.node).id ?? null) : null;
  return JSON.stringify([...CHANGE_IDENTITY.map((key) => change[key] ?? null), inserted]);
}

class ChangeList {
  readonly items: HistoryChange[] = [];
  constructor(
    private readonly was: HistoryNames,
    private readonly now: HistoryNames,
  ) {}

  put(place: Pick<Place, 'layer' | 'labels'>, before: string, after: string): void {
    this.items.push({ layer: place.layer, field: place.labels.join(' · '), before, after });
  }

  fields(place: Place, before: DesignObject, after: DesignObject): void {
    const stored = new Set([...Object.keys(after), ...Object.keys(before)]);
    const leading = LEADING_FIELDS.filter((key) => stored.has(key));
    for (const key of new Set([...leading, ...stored])) {
      const path = [...place.path, key];
      this.value({ ...place, path, labels: [...place.labels, fieldLabel(path)] }, before[key], after[key]);
    }
  }

  value(place: Place, before: DesignJson | undefined, after: DesignJson | undefined): void {
    if (before === after) return;
    if (before !== undefined && after !== undefined) {
      if (equalDesignValues(before, after)) return;
      if (isDesignObject(before) && isDesignObject(after)) {
        const single =
          singleValueText(before, place.path, this.was) ?? singleValueText(after, place.path, this.now);
        if (single === undefined) {
          this.fields(place, before, after);
          return;
        }
      }
      if (isRows(before) && isRows(after)) {
        this.rows(place, before, after);
        return;
      }
    }
    const missing = place.missing ?? inheritedLabel(place.path);
    const left = before === undefined && missing ? missing : valueText(before, place.path, this.was);
    const right = after === undefined && missing ? missing : valueText(after, place.path, this.now);
    // Two different values can read the same, such as two layers with one name. Their source tells them apart.
    if (left === right) this.put(place, sourceText(before) ?? left, sourceText(after) ?? right);
    else this.put(place, left, right);
  }

  private row(place: Place, name: string): Place {
    return {
      ...place,
      labels: [...place.labels.slice(0, -1), `${place.labels.at(-1) ?? ''} ${name}`.trim()],
    };
  }

  private rows(place: Place, before: Rows, after: Rows): void {
    const oldKeys = rowKeys(before);
    const newKeys = rowKeys(after);
    if (oldKeys === undefined || newKeys === undefined) {
      this.rowsByPosition(place, before, after);
      return;
    }
    const name = (row: DesignObject, index: number) => asText(row.name) ?? String(index + 1);
    const old = new Map(before.map((row, index) => [oldKeys[index] ?? '', row]));
    const current = new Map(after.map((row, index) => [newKeys[index] ?? '', name(row, index)]));
    after.forEach((row, index) =>
      this.value(this.row(place, name(row, index)), old.get(newKeys[index] ?? ''), row),
    );
    before.forEach((row, index) => {
      if (!current.has(oldKeys[index] ?? '')) this.value(this.row(place, name(row, index)), row, undefined);
    });
    this.order(place, oldKeys, newKeys, (key) => current.get(key) ?? key);
  }

  private rowsByPosition(place: Place, before: Rows, after: Rows): void {
    const shared = Math.min(before.length, after.length);
    const same = (a: DesignObject | undefined, b: DesignObject | undefined) =>
      a !== undefined && b !== undefined && equalDesignValues(a, b);
    let head = 0;
    while (head < shared && same(before[head], after[head])) head++;
    let tail = 0;
    while (tail < shared - head && same(before.at(-1 - tail), after.at(-1 - tail))) tail++;
    const end = Math.max(before.length, after.length) - tail;
    for (let index = head; index < end; index++) {
      const left = index < before.length - tail ? before[index] : undefined;
      const right = index < after.length - tail ? after[index] : undefined;
      this.value(this.row(place, String(index + 1)), left, right);
    }
  }

  /** Reports a changed order of the entries both sides hold, leaving out the ends that did not move. */
  order(
    place: Pick<Place, 'layer' | 'labels'>,
    before: readonly string[],
    after: readonly string[],
    name: (key: string) => string,
  ): void {
    const old = new Set(before);
    const current = new Set(after);
    const left = before.filter((key) => current.has(key));
    const right = after.filter((key) => old.has(key));
    const first = left.findIndex((key, index) => key !== right[index]);
    if (first < 0) return;
    let last = left.length;
    while (left[last - 1] === right[last - 1]) last--;
    const moved = (keys: readonly string[], word: (key: string) => string) =>
      keys.slice(first, last).map(word).join(', ');
    const same = moved(left, name) === moved(right, name);
    const word = same ? (key: string) => key : name;
    const labels = [...place.labels.slice(0, -1), `${place.labels.at(-1) ?? ''} 순서`];
    this.put({ ...place, labels }, moved(left, word), moved(right, word));
  }

  /** Changes a state makes to its screen, or an instance makes to its component. */
  overrides(prefix: string, label: string, missing: string, before: Rows, after: Rows): void {
    const old = keyed(before, changeKey);
    const current = keyed(after, changeKey);
    for (const [key, change] of current) this.override(prefix, missing, old.get(key), change);
    for (const [key, change] of old) if (!current.has(key)) this.override(prefix, missing, change, undefined);
    this.order({ layer: prefix, labels: [label] }, [...old.keys()], [...current.keys()], (key) => {
      const change = current.get(key) ?? {};
      return this.targetName(change, this.now);
    });
  }

  private targetName(change: DesignObject, names: HistoryNames): string {
    if (change.op === 'insert') return layerName(asObject(change.node));
    const target = asObject(change.target);
    return singleValueText(target, ['target'], names) ?? addressName(names, target);
  }

  private override(
    prefix: string,
    missing: string,
    before: DesignObject | undefined,
    after: DesignObject | undefined,
  ): void {
    const change = after ?? before ?? {};
    const names = after === undefined ? this.was : this.now;
    const target = this.targetName(change, names);
    const place = { layer: prefix === '' ? target : `${prefix} › ${target}`, path: [], labels: [], missing };
    const op = asText(change.op) ?? '';
    if (op === 'set' || op === 'run') {
      const path = op === 'run' ? ['text', 'runs'] : [];
      const labels = op === 'run' ? [`${fieldLabel(path)} ${asText(change.run) ?? ''}`.trim()] : [];
      this.fields({ ...place, path, labels }, asObject(before?.fields), asObject(after?.fields));
      return;
    }
    const at = this.overriddenField(op, change, names);
    const edit = (side: DesignObject | undefined): DesignJson | undefined => {
      if (side === undefined) return undefined;
      if (op === 'hide') return '숨김';
      if (op === 'mask') return '값 지움';
      if (op === 'leaf' || op === 'input') return side.value;
      if (op === 'move' || op === 'insert') return side.at;
      if (op === 'slot') return side.assignment;
      return without(side, ['op', 'target']);
    };
    this.value({ ...place, ...at }, edit(before), edit(after));
  }

  private overriddenField(
    op: string,
    change: DesignObject,
    names: HistoryNames,
  ): Pick<Place, 'path' | 'labels'> {
    const prop = asText(change.prop) ?? '';
    if (op === 'leaf' || op === 'mask') {
      const path = (asText(change.path) ?? '').split('.');
      return { path, labels: path.map((_, index) => fieldLabel(path.slice(0, index + 1))) };
    }
    if (op === 'input') {
      const target = asObject(change.target);
      const node = names.layer(asText(target.owner) ?? '', asText(target.node) ?? '');
      return {
        path: ['inputs', prop],
        labels: [fieldLabel(['inputs']), names.input(asText(node?.component) ?? '', prop)],
      };
    }
    const labels: Record<string, string> = {
      hide: fieldLabel(['visible']),
      move: '옮긴 위치',
      insert: '넣은 위치',
      slot: `슬롯 ${prop}`,
    };
    return { path: ['at'], labels: [labels[op] ?? wordFor(OPERATIONS, op) ?? op] };
  }

  layers(before: ReadonlyMap<string, HistoryLayer>, after: ReadonlyMap<string, HistoryLayer>): void {
    const name = layerLabels(before, after);
    const added = freshCounts(after, before);
    const removed = freshCounts(before, after);
    for (const [id, layer] of after) {
      const old = before.get(id);
      if (old !== undefined) this.layer(name(layer), old, layer, name);
      else if (layer.parent === null || before.has(layer.parent.id))
        this.put({ layer: name(layer), labels: ['레이어'] }, '없음', layerText(layer, added.get(id) ?? 0));
    }
    for (const [id, layer] of before)
      if (!after.has(id) && (layer.parent === null || after.has(layer.parent.id)))
        this.put({ layer: name(layer), labels: ['레이어'] }, layerText(layer, removed.get(id) ?? 0), '없음');
    const oldOrder = childOrder(before);
    for (const [key, { parent, ids }] of childOrder(after))
      this.order(
        { layer: name(parent), labels: [fieldLabel(['children'])] },
        oldOrder.get(key)?.ids ?? [],
        ids,
        (id) => {
          const layer = after.get(id);
          return layer === undefined ? id : name(layer);
        },
      );
  }

  private layer(
    label: string,
    before: HistoryLayer,
    after: HistoryLayer,
    name: (layer: HistoryLayer) => string,
  ): void {
    const place = { layer: label, path: [], labels: [] };
    const apart = ['id', 'inputs', 'overrides', ...LAYER_FIELDS];
    this.fields(place, without(before.node, apart), without(after.node, apart));
    const inputs = [asObject(before.node.inputs), asObject(after.node.inputs)] as const;
    const component = asText(after.node.component) ?? '';
    for (const prop of new Set(inputs.flatMap((side) => Object.keys(side)))) {
      const labels = [fieldLabel(['inputs']), this.now.input(component, prop)];
      this.value({ ...place, path: ['inputs', prop], labels }, inputs[0][prop], inputs[1][prop]);
    }
    this.overrides(
      label,
      '덮어쓴 값',
      '원본과 같음',
      asObjects(before.node.overrides),
      asObjects(after.node.overrides),
    );
    const held = (layer: HistoryLayer) =>
      layer.parent === null ? '최상위' : `${name(layer.parent)}${holderText(layer.place)}`;
    if (before.parent?.id !== after.parent?.id || before.place !== after.place)
      this.put({ layer: label, labels: [fieldLabel(['parent'])] }, held(before), held(after));
  }
}

function holderText(place: string): string {
  if (place.startsWith('slots.')) return ` · 슬롯 ${place.slice('slots.'.length)}`;
  return place === 'children' ? '' : ` · ${place === 'source' ? '마스크 원본' : fieldLabel([place])}`;
}

/** Layer names repeat often, so a name two layers share is followed by the layer id. */
function layerLabels(...sides: readonly ReadonlyMap<string, HistoryLayer>[]) {
  const owners = new Map<string, string>();
  const shared = new Set<string>();
  for (const layers of sides)
    for (const [id, layer] of layers) {
      const name = layerName(layer.node);
      if ((owners.get(name) ?? id) !== id) shared.add(name);
      owners.set(name, id);
    }
  return (layer: HistoryLayer): string => {
    const name = layerName(layer.node);
    return shared.has(name) && name !== layer.id ? `${name} (${layer.id})` : name;
  };
}

/** For each layer only `layers` holds, how many layers came or went with it. */
function freshCounts(
  layers: ReadonlyMap<string, HistoryLayer>,
  other: ReadonlyMap<string, HistoryLayer>,
): ReadonlyMap<string, number> {
  const counts = new Map<string, number>();
  // Children follow their parents in the map, so walking backwards completes a count before it is passed up.
  for (const [id, layer] of [...layers].reverse()) {
    if (other.has(id) || layer.parent === null || other.has(layer.parent.id)) continue;
    counts.set(layer.parent.id, (counts.get(layer.parent.id) ?? 0) + (counts.get(id) ?? 0) + 1);
  }
  return counts;
}

function layerText(layer: HistoryLayer, inner: number): string {
  const kind = wordFor(NODE_KINDS, asText(layer.node.kind) ?? '') ?? asText(layer.node.kind) ?? '레이어';
  const text = asText(layer.node.text);
  return [kind, ...(text ? [text] : []), ...(inner > 0 ? [`하위 레이어 ${inner}개`] : [])].join(' · ');
}

function childOrder(layers: ReadonlyMap<string, HistoryLayer>) {
  const order = new Map<string, { readonly parent: HistoryLayer; readonly ids: string[] }>();
  for (const [id, { parent, place }] of layers) {
    if (parent === null) continue;
    const key = JSON.stringify([parent.id, place]);
    const entry = order.get(key) ?? { parent, ids: [] };
    entry.ids.push(id);
    order.set(key, entry);
  }
  return order;
}

/** Every stored difference between two versions of one design block, in the words of the editor. */
export function designChanges(
  before: DesignObject,
  after: DesignObject,
  was: HistoryNames,
  now: HistoryNames,
): readonly HistoryChange[] {
  const list = new ChangeList(was, now);
  const kind = asText(after.kind) ?? '';
  const apart = ['root', ...(kind === 'state' ? ['changes'] : [])];
  list.fields({ layer: '', path: [kind], labels: [] }, without(before, apart), without(after, apart));
  list.layers(blockLayers(before), blockLayers(after));
  if (kind === 'state')
    list.overrides('', '상태 변경', '화면과 같음', asObjects(before.changes), asObjects(after.changes));
  return list.items;
}

export function fieldChanges(
  root: string,
  before: DesignObject,
  after: DesignObject,
  was: HistoryNames,
  now: HistoryNames,
): readonly HistoryChange[] {
  const list = new ChangeList(was, now);
  list.fields({ layer: '', path: [root], labels: [] }, before, after);
  return list.items;
}
