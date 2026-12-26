import {
  equalDesignValues,
  isDesignObject,
  type DesignJson,
  type DesignObject,
} from '../document/designBlock';
import { asObject, asObjects, asText } from './designValue';
import { alignedEdits, layerBehind } from './historyAlignment';
import { fieldLabel, inheritedLabel, NODE_KINDS, valueLabel, wordFor } from './historyLabels';
import { layerName } from './historyLayerName';
import { blockLayers, LAYER_FIELDS, stateParts, type HistoryLayer } from './historyLayers';
import type { HistoryNames } from './historyNames';
import {
  arrangement,
  isEntry,
  isPosition,
  settledChanges,
  targetKey,
  type Position,
  type SettledEdit,
  type SettledTarget,
} from './historyOverrides';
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
};
type Rows = readonly DesignObject[];
/** A stored value and the words for it. */
type Side = readonly [DesignJson | undefined, string];

const LEADING_FIELDS = ['kind', 'code', 'name', 'entry', 'description', 'text'];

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

function sourceText(value: DesignJson | undefined): string | undefined {
  return value === undefined ? undefined : JSON.stringify(value);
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
    const missing = inheritedLabel(place.path) ?? '없음';
    const left = before === undefined ? missing : valueText(before, place.path, this.was);
    const right = after === undefined ? missing : valueText(after, place.path, this.now);
    this.pair(place, [before, left], [after, right]);
  }

  private pair(place: Place, before: Side, after: Side): void {
    const [was, left] = before;
    const [now, right] = after;
    // Two different values can read the same, such as two layers with one name. Their source tells them apart.
    if (left === right) this.put(place, sourceText(was) ?? left, sourceText(now) ?? right);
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
    const taken = new Set(current.values());
    before.forEach((row, index) => {
      const key = oldKeys[index] ?? '';
      if (current.has(key)) return;
      // An entry known by its number can share it with another one that took its place.
      const label = name(row, index);
      this.value(this.row(place, taken.has(label) ? `${label} (${key})` : label), row, undefined);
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
    const word = same ? (key: string) => `${name(key)} (${key})` : name;
    const labels = [...place.labels.slice(0, -1), `${place.labels.at(-1) ?? ''} 순서`];
    this.put({ ...place, labels }, moved(left, word), moved(right, word));
  }

  /** Changes a state makes to its screen, or an instance makes to its component. */
  overrides(prefix: string, missing: string, before: Overrides, after: Overrides): void {
    const old = new Map(settledChanges(before.changes, before.owner));
    const current = new Map(settledChanges(after.changes, after.owner));
    for (const [key, { target, edits }] of old) {
      const now = current.get(key);
      if (now === undefined) continue;
      const [left, right] = alignedEdits(
        { edits, layer: () => layerBehind(this.was, target, before.holder) },
        { edits: now.edits, layer: () => layerBehind(this.now, now.target, after.holder) },
      );
      old.set(key, { target, edits: left });
      current.set(key, { target: now.target, edits: right });
    }
    const name = this.targetNames(old, current);
    for (const key of new Set([...current.keys(), ...old.keys()])) {
      const left = old.get(key)?.edits ?? new Map<string, SettledEdit>();
      const right = current.get(key)?.edits ?? new Map<string, SettledEdit>();
      const target = current.get(key)?.target ?? old.get(key)?.target ?? {};
      const layer = prefix === '' ? name(key) : `${prefix} › ${name(key)}`;
      // What a state adds has no counterpart on the screen; it falls back to the component it was made from.
      const inner = asText(asObjects(target.via)[0]?.owner) ?? asText(target.owner);
      const fallback = inner === after.owner || inner === before.owner ? '원본과 같음' : missing;
      for (const edit of new Set([...right.keys(), ...left.keys()]))
        this.settled(layer, target, fallback, left.get(edit), right.get(edit));
    }
    this.positions(prefix, old, current, name);
  }

  private targetNames(...sides: readonly ReadonlyMap<string, SettledTarget>[]): (key: string) => string {
    const names = new Map<string, string>();
    const ids = new Map<string, string>();
    for (const [side, targets] of [...sides].reverse().entries())
      for (const [key, { target }] of targets) {
        if (names.has(key)) continue;
        const words = side === 0 ? this.now : this.was;
        names.set(key, singleValueText(target, ['target'], words) ?? '');
        ids.set(key, asText(target.node) ?? key);
      }
    const seen = new Set<string>();
    const shared = new Set<string>();
    for (const name of names.values()) (seen.has(name) ? shared : seen).add(name);
    return (key) => {
      const name = names.get(key) ?? key;
      return shared.has(name) && ids.get(key) !== name ? `${name} (${ids.get(key) ?? key})` : name;
    };
  }

  private settled(
    layer: string,
    target: DesignObject,
    missing: string,
    before: SettledEdit | undefined,
    after: SettledEdit | undefined,
  ): void {
    const edit = after ?? before;
    if (edit === undefined) return;
    const names = after === undefined ? this.was : this.now;
    const place = { layer, ...editPlace(edit, target, names) };
    const entryPosition = isPosition(edit.path.at(-1)) && edit.path.length > 1;
    if (before?.value !== undefined && after?.value !== undefined && !entryPosition) {
      this.value(place, before.value, after.value);
      return;
    }
    if (before && after && equalDesignValues(before.value ?? null, after.value ?? null)) return;
    const absent = edit.added || before?.added === true ? '없음' : missing;
    const words = (side: SettledEdit | undefined, sideNames: HistoryNames): string => {
      if (side === undefined) return absent;
      if (side.value === undefined) return isEntry(side.path.at(-1)) ? '삭제' : '값 지움';
      return entryPosition
        ? positionText(asObject(side.value))
        : valueText(side.value, place.path, sideNames);
    };
    this.pair(place, [before?.value, words(before, this.was)], [after?.value, words(after, this.now)]);
  }

  /** The same positions given in another order can still arrange the layers differently. */
  private positions(
    prefix: string,
    before: ReadonlyMap<string, SettledTarget>,
    after: ReadonlyMap<string, SettledTarget>,
    name: (key: string) => string,
  ): void {
    const old = positionLists(before);
    for (const [key, list] of positionLists(after)) {
      const earlier = old.get(key)?.positions ?? [];
      const at = new Map(earlier.map((position) => [position.key, position.at]));
      const same = list.positions.filter((position) =>
        equalDesignValues(at.get(position.key) ?? null, position.at),
      );
      const kept = new Set(same.map((position) => position.key));
      const { target, path } = list;
      const place =
        path === undefined
          ? {
              layer: [prefix, this.parentName(target)].filter(Boolean).join(' › '),
              labels: [fieldLabel(['children'])],
            }
          : {
              layer: [prefix, name(targetKey(target))].filter(Boolean).join(' › '),
              labels: editPlace({ path, value: null, added: false }, target, this.now).labels,
            };
      const sibling = path === undefined ? targetKey : (id: DesignJson | undefined) => `#${asText(id) ?? ''}`;
      this.order(
        place,
        arrangement(
          earlier.filter((position) => kept.has(position.key)),
          sibling,
        ),
        arrangement(same, sibling),
        path === undefined ? name : (id) => id.slice(1),
      );
    }
  }

  private parentName(parent: DesignObject): string {
    return singleValueText(parent, ['parent'], this.now) ?? '';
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
      '원본과 같음',
      { owner: '', changes: asObjects(before.node.overrides), holder: before.node },
      { owner: '', changes: asObjects(after.node.overrides), holder: after.node },
    );
    const held = (layer: HistoryLayer) =>
      layer.parent === null ? '최상위' : `${name(layer.parent)}${holderText(layer.place)}`;
    if (before.parent?.id !== after.parent?.id || before.place !== after.place)
      this.put({ layer: label, labels: [fieldLabel(['parent'])] }, held(before), held(after));
  }
}

type Overrides = {
  readonly owner: string;
  readonly changes: Rows;
  /** The instance that carries the changes. */
  readonly holder?: DesignObject;
};

function stateChanges(state: DesignObject): Overrides {
  return { owner: asText(state.id) ?? '', changes: stateParts(state).changes };
}

function editPlace(
  edit: SettledEdit,
  target: DesignObject,
  names: HistoryNames,
): Pick<Place, 'path' | 'labels'> {
  const path: string[] = [];
  const labels: string[] = [];
  for (const step of edit.path) {
    if (isEntry(step)) {
      labels.push(`${labels.pop() ?? ''} ${step.slice(1)}`.trim());
    } else if (isPosition(step)) {
      path.push('at');
      labels.push(labels.length > 0 ? fieldLabel(['edge']) : edit.added ? '넣은 위치' : '옮긴 위치');
    } else {
      path.push(step);
      if (path.length === 2 && path[0] === 'slots') labels.splice(0, 1, `슬롯 ${step}`);
      else if (path.length === 2 && path[0] === 'inputs') {
        const node = names.layer(asText(target.owner) ?? '', asText(target.node) ?? '');
        labels.push(names.input(asText(node?.component) ?? '', step));
      } else labels.push(fieldLabel(path));
    }
  }
  return { path, labels };
}

function positionText({ edge, before, after }: DesignObject): string {
  if (edge !== undefined) return valueLabel(['edge'], asText(edge) ?? '') ?? '없음';
  return before === undefined ? `${asText(after) ?? ''} 뒤` : `${asText(before) ?? ''} 앞`;
}

type PositionList = {
  /** The layer that holds the list. For a list of layers this is the parent itself. */
  readonly target: DesignObject;
  readonly path?: readonly string[];
  readonly positions: Position[];
};

/** The positions a list of changes gives, by the layer or the list the placed things share. */
function positionLists(targets: ReadonlyMap<string, SettledTarget>): ReadonlyMap<string, PositionList> {
  const lists = new Map<string, PositionList>();
  for (const [key, { target, edits }] of targets)
    for (const { path, value } of edits.values()) {
      if (!isPosition(path.at(-1)) || !isDesignObject(value)) continue;
      const layers = path.length === 1;
      const parent = asObject(value.parent);
      const list = path.slice(0, -2);
      const id = layers ? targetKey(parent) : JSON.stringify([key, list]);
      const entry = lists.get(id) ?? {
        target: layers ? parent : target,
        ...(layers ? {} : { path: list }),
        positions: [],
      };
      entry.positions.push({ key: layers ? key : (path.at(-2) ?? ''), at: value });
      lists.set(id, entry);
    }
  return lists;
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
  if (kind === 'state') list.overrides('', '화면과 같음', stateChanges(before), stateChanges(after));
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
