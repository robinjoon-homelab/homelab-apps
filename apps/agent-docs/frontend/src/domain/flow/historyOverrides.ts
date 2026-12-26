import { isDesignObject, type DesignJson, type DesignObject } from '../document/designBlock';
import { designAddress, designAddressKey } from './designAddress';
import { placed } from './designChanges';
import { asObject, asObjects, asText, editDesignValue } from './designValue';
import { layerName } from './historyLayerName';
import { singleValueText, type HistoryNames } from './historyValue';

/**
 * What is left of all the changes a state or an instance makes to one field. The editor appends a change unless
 * the one right before it edits the same field, so only the settled value says what a reader sees.
 */
export type SettledEdit = {
  /** Field names. `#id` steps into the entry of a list, and `@` is the position of the layer or entry before it. */
  readonly path: readonly string[];
  /** Nothing when the last change cleared the field or removed the entry. */
  readonly value: DesignJson | undefined;
  /** The changes brought this in themselves, so nothing stands behind it. */
  readonly added: boolean;
};
export type SettledTarget = {
  readonly target: DesignObject;
  readonly edits: ReadonlyMap<string, SettledEdit>;
};
type Write = {
  readonly path: readonly string[];
  readonly value: DesignJson | undefined;
  readonly action?: 'add' | 'remove';
};

const POSITION = '@';
const DETAIL_FIELDS: Record<string, readonly string[]> = {
  fills: ['style', 'fills'],
  strokes: ['style', 'strokes'],
  effects: ['style', 'effects'],
  textFills: ['style', 'text', 'fills'],
  runs: ['text', 'runs'],
  paragraphs: ['text', 'paragraphs'],
  vertices: ['network', 'vertices'],
  segments: ['network', 'segments'],
  regions: ['network', 'regions'],
};
/** Enough to tell a single value from a group of fields, which does not depend on any name. */
const UNNAMED: HistoryNames = {
  screenCode: () => '',
  reference: () => undefined,
  design: () => undefined,
  layer: () => undefined,
  input: (_, prop) => prop,
  elements: () => [],
};

export const isEntry = (step: string | undefined): boolean => step?.startsWith('#') === true;
export const isPosition = (step: string | undefined): boolean => step === POSITION;
const entry = (id: DesignJson | undefined): string => `#${asText(id) ?? ''}`;
const split = (path: DesignJson | undefined): string[] => (asText(path) ?? '').split('.');

/** The fields a merge writes. Values that only make sense as a whole, such as a size, stay together. */
function leaves(fields: DesignObject, prefix: readonly string[]): Write[] {
  return Object.entries(fields).flatMap(([key, value]) => {
    const path = [...prefix, key];
    return isDesignObject(value) && singleValueText(value, path, UNNAMED) === undefined
      ? leaves(value, path)
      : [{ path, value }];
  });
}

function detailField(collection: DesignJson | undefined, first: boolean): readonly string[] {
  const name = asText(collection) ?? '';
  if (first) return DETAIL_FIELDS[name] ?? [name];
  return name === 'textFills' ? ['style', 'fills'] : [name];
}

function detailPath(parts: readonly DesignObject[]): string[] {
  return parts.flatMap(({ collection, id }, index) => [...detailField(collection, index === 0), entry(id)]);
}

function listPath(change: DesignObject): string[] {
  const hops = asObjects(change.within).flatMap((hop) => [
    entry(hop.itemKey),
    'fields',
    asText(hop.field) ?? '',
  ]);
  return ['inputs', asText(change.prop) ?? '', ...hops];
}

/** The assigned layers are compared as layers, so the slot itself only says which ones it holds. */
function assignment(value: DesignJson | undefined): DesignJson | undefined {
  const { fallback, children } = asObject(value);
  if (fallback === true) return '기본 내용';
  return Array.isArray(children) ? asObjects(children).map(layerName) : value;
}

function addition(
  path: readonly string[],
  item: DesignJson | undefined,
  at: DesignJson | undefined,
): Write[] {
  const position: Write = { path: [...path, POSITION], value: at, action: 'add' };
  return [{ path, value: item, action: 'add' }, ...(at === undefined ? [] : [position])];
}

function writesOf(change: DesignObject, index: number): Write[] {
  const { op, value, at, item } = change;
  switch (op) {
    case 'set':
      return leaves(asObject(change.fields), []);
    case 'leaf':
      return [{ path: split(change.path), value }];
    case 'mask':
      return [{ path: split(change.path), value: undefined }];
    case 'hide':
      return [{ path: ['visible'], value: false }];
    case 'input':
      return [{ path: listPath(change), value }];
    case 'slot':
      return [{ path: ['slots', asText(change.prop) ?? ''], value: assignment(change.assignment) }];
    case 'run':
      return leaves(asObject(change.fields), ['text', 'runs', entry(change.run)]);
    case 'move':
      return [{ path: [POSITION], value: at }];
    case 'insert':
      return [{ path: [POSITION], value: at, action: 'add' }];
    case 'detailSet':
      return [{ path: [...detailPath(asObjects(change.parts)), ...split(change.field)], value }];
    case 'detailMask':
      return [{ path: [...detailPath(asObjects(change.parts)), ...split(change.field)], value: undefined }];
    case 'detailInsert': {
      const parents = asObjects(change.parents);
      const list = [...detailPath(parents), ...detailField(change.collection, parents.length === 0)];
      return addition([...list, entry(asObject(item).id)], item, at);
    }
    case 'detailRemove':
      return [{ path: detailPath(asObjects(change.parts)), value: undefined, action: 'remove' }];
    case 'detailMove':
      return [{ path: [...detailPath(asObjects(change.parts)), POSITION], value: at }];
    case 'itemSet':
      return [
        { path: [...listPath(change), entry(change.itemKey), 'fields', asText(change.field) ?? ''], value },
      ];
    case 'itemInsert':
      return addition([...listPath(change), entry(asObject(item).itemKey)], item, at);
    case 'itemRemove':
      return [{ path: [...listPath(change), entry(change.itemKey)], value: undefined, action: 'remove' }];
    case 'itemMove':
      return [{ path: [...listPath(change), entry(change.itemKey), POSITION], value: at }];
    default: {
      // An operation this client does not know is shown as it is stored rather than guessed at.
      const rest = Object.fromEntries(
        Object.entries(change).filter(([key]) => key !== 'op' && key !== 'target'),
      );
      return [{ path: [asText(op) ?? '', `#${index + 1}`], value: rest }];
    }
  }
}

export const pathKey = (path: readonly string[]): string => JSON.stringify(path);
export const entryId = (row: DesignObject): string => entry(row.id ?? row.itemKey);
const isRemoved = (edit: SettledEdit): boolean => edit.value === undefined && isEntry(edit.path.at(-1));

/** An earlier edit that already holds the field, so the new one lands inside its value. */
function holder(edits: ReadonlyMap<string, SettledEdit>, path: readonly string[]): SettledEdit | undefined {
  for (let depth = 1; depth < path.length; depth++) {
    const edit = edits.get(pathKey(path.slice(0, depth)));
    const step = path[depth];
    if (edit === undefined) continue;
    if (isRemoved(edit)) return edit;
    if (isPosition(step)) continue;
    const list = Array.isArray(edit.value);
    const single = isDesignObject(edit.value) && entryId(edit.value) === step;
    if (isEntry(step) ? list || single : !list) return edit;
  }
  return undefined;
}

function rowAt(value: DesignJson | undefined, step: string): DesignObject | undefined {
  // A stroke holds its paint directly instead of in a list.
  const rows = Array.isArray(value) ? asObjects(value) : isDesignObject(value) ? [value] : [];
  return rows.find((row) => entryId(row) === step);
}

export function valueAt(value: DesignJson | undefined, path: readonly string[]): DesignJson | undefined {
  return path.reduce<DesignJson | undefined>(
    (held, step) => (isEntry(step) ? rowAt(held, step) : asObject(held)[step]),
    value,
  );
}

/**
 * The value with the field or entry at `path` replaced, or taken out when there is nothing to put there. A list that is
 * not there yet starts with the entry added to it.
 */
export function editInside(
  value: DesignJson | undefined,
  path: readonly string[],
  next: DesignJson | undefined,
): DesignJson | undefined {
  const [step, ...rest] = path;
  if (step === undefined) return next;
  if (!isEntry(step))
    return editDesignValue(asObject(value), [step], (inner) => editInside(inner, rest, next));
  if (value === undefined) return rest.length === 0 && isDesignObject(next) ? [next] : undefined;
  if (!Array.isArray(value)) return rowAt(value, step) === undefined ? value : editInside(value, rest, next);
  const rows = asObjects(value);
  const row = rowAt(rows, step);
  const others = rows.filter((candidate) => candidate !== row);
  if (rest.length === 0) return isDesignObject(next) ? [...others, next] : others;
  if (row === undefined) return rows;
  if (!isPosition(rest[0]))
    return rows.map((candidate) => (candidate === row ? asObject(editInside(row, rest, next)) : candidate));
  const moved = placed(others, row, asObject(next), row.id === undefined ? 'itemKey' : 'id');
  return moved === others ? rows : moved;
}

/** Whether an edit goes through a list entry the layer does not have, so that it draws nothing. */
function missesEntry(layer: DesignObject, { path, value }: SettledEdit): boolean {
  let held: DesignJson | undefined = layer;
  for (const [index, step] of path.entries()) {
    if (isEntry(step)) {
      const adds = index === path.length - 1 && isDesignObject(value);
      held = rowAt(held, step);
      if (held === undefined) return !adds;
    } else {
      // Plain words give way to the list the edit expects, which does change what is drawn.
      if (held !== undefined && !isDesignObject(held)) return false;
      held = asObject(held)[step];
    }
  }
  return false;
}

export function editedLayer(layer: DesignObject, edits: SettledTarget['edits']): DesignObject {
  return [...edits.values()].reduce(
    (current, edit) =>
      missesEntry(current, edit) ? current : asObject(editInside(current, edit.path, edit.value)),
    layer,
  );
}

function settle(edits: Map<string, SettledEdit>, { path, value, action }: Write): void {
  const outer = holder(edits, path);
  if (outer !== undefined) {
    if (isRemoved(outer)) return;
    const inside = editInside(outer.value, path.slice(outer.path.length), value);
    edits.set(pathKey(outer.path), { ...outer, value: inside });
    return;
  }
  const key = pathKey(path);
  const earlier = edits.get(key);
  for (const [other, edit] of edits)
    if (path.every((step, index) => edit.path[index] === step)) edits.delete(other);
  if (action === 'remove' && earlier?.added === true) return;
  edits.set(key, { path, value, added: action === 'add' || earlier?.added === true });
}

export function targetKey(value: DesignJson | undefined): string {
  const address = designAddress(value);
  return address === undefined ? JSON.stringify(value ?? null) : designAddressKey(address);
}

/** What a list of changes comes down to, by the layer it edits. `owner` is the block that holds the list. */
export function settledChanges(
  changes: readonly DesignObject[],
  owner: string,
): ReadonlyMap<string, SettledTarget> {
  const targets = new Map<string, { target: DesignObject; edits: Map<string, SettledEdit> }>();
  changes.forEach((change, index) => {
    const target =
      change.op === 'insert' ? { owner, node: asObject(change.node).id ?? '' } : asObject(change.target);
    const key = targetKey(target);
    const settled = targets.get(key) ?? { target, edits: new Map<string, SettledEdit>() };
    targets.set(key, settled);
    for (const write of writesOf(change, index)) settle(settled.edits, write);
  });
  return targets;
}

export type Position = {
  readonly key: string;
  readonly at: DesignObject;
};

/**
 * Where placed entries end up around the ones that were there before. Two orders of the same changes can come to the
 * same arrangement, so this and not the order of the changes tells whether anything moved.
 */
export function arrangement(
  positions: readonly Position[],
  siblingKey: (sibling: DesignJson | undefined) => string,
): readonly string[] {
  const first: string[] = [];
  const last: string[] = [];
  const around = new Map<string, string[]>();
  const placedKeys = new Set(positions.map(({ key }) => key));
  for (const { key, at } of positions) {
    for (const group of [first, ...around.values(), last]) {
      const index = group.indexOf(key);
      if (index >= 0) group.splice(index, 1);
    }
    if (at.before === undefined && at.after === undefined) {
      if (at.edge === 'first') first.unshift(key);
      else last.push(key);
      continue;
    }
    const sibling = siblingKey(at.before ?? at.after);
    let group = [first, ...around.values(), last].find((candidate) => candidate.includes(sibling));
    if (group === undefined) {
      group = [sibling];
      around.set(sibling, group);
    }
    group.splice(group.indexOf(sibling) + (at.after === undefined ? 0 : 1), 0, key);
  }
  const middle = [...around].sort(([a], [b]) => (a < b ? -1 : 1)).flatMap(([, group]) => group);
  return [...first, ...middle, ...last].filter((key) => placedKeys.has(key));
}
