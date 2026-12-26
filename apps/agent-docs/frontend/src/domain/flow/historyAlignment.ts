import type { DesignJson, DesignObject } from '../document/designBlock';
import { applyNodeChange } from './designChanges';
import { asObject, asObjects, asText } from './designValue';
import type { HistoryNames } from './historyNames';
import {
  editInside,
  entryId,
  isEntry,
  isPosition,
  pathKey,
  targetKey,
  type SettledEdit,
} from './historyOverrides';

type Edits = ReadonlyMap<string, SettledEdit>;
type Side = { readonly edits: Edits; readonly layer: () => DesignObject };

/** The variants an instance picks with its inputs, as changes of the layers they set. */
function variantChanges(names: HistoryNames, instance: DesignObject): DesignObject[] {
  const component = names.design(asText(instance.component) ?? '') ?? {};
  const props = asObjects(component.props);
  return asObjects(component.variants)
    .filter(({ when }) => {
      const { prop, choice } = asObject(when);
      const picked = asObject(instance.inputs)[asText(prop) ?? ''];
      return choice === (picked ?? props.find(({ id }) => id === prop)?.initial);
    })
    .map(({ target, set }) => ({ op: 'variant', target: target ?? null, fields: set ?? {} }));
}

/**
 * The layer a change edits, as it is without the change: its definition with what the instances around it set.
 * `holder` is the instance whose own list of changes is being read.
 */
export function layerBehind(names: HistoryNames, target: DesignObject, holder?: DesignObject): DesignObject {
  const { owner, node } = target;
  const hops = asObjects(target.via);
  const apply = (layer: DesignObject, changes: readonly DesignObject[], depth: number): DesignObject => {
    const key = targetKey({ owner: owner ?? null, node: node ?? null, via: hops.slice(depth) });
    return changes
      .filter((change) => targetKey(change.target) === key)
      .reduce((current, change) => applyNodeChange(current, change, (value) => value), layer);
  };
  let layer = names.layer(asText(owner) ?? '', asText(node) ?? '') ?? {};
  for (let index = hops.length - 1; index >= 0; index--) {
    const hop = hops[index] ?? {};
    const instance = names.layer(asText(hop.owner) ?? '', asText(hop.instance) ?? '') ?? {};
    const changes = [...variantChanges(names, instance), ...asObjects(instance.overrides)];
    layer = apply(layer, changes, index + 1);
  }
  return holder === undefined ? layer : apply(layer, variantChanges(names, holder), 0);
}

function valueAt(layer: DesignObject, path: readonly string[]): DesignJson | undefined {
  return path.reduce<DesignJson | undefined>((value, step) => {
    if (!isEntry(step)) return asObject(value)[step];
    const rows = Array.isArray(value) ? asObjects(value) : [asObject(value)];
    return rows.find((row) => entryId(row) === step);
  }, layer);
}

/** The keys of every field that holds an edited one. */
function holders(edits: Edits): ReadonlySet<string> {
  return new Set(
    [...edits.values()].flatMap(({ path }) =>
      path.slice(1).map((_, index) => pathKey(path.slice(0, index + 1))),
    ),
  );
}

/** Folds the edits inside `path` into the value the layer has there, so that the field can be compared whole. */
function lift(
  edits: Map<string, SettledEdit>,
  path: readonly string[],
  other: Edits,
  layer: () => DesignObject,
): void {
  const inner = [...edits].filter(
    ([key, edit]) =>
      edit.path.length > path.length &&
      path.every((step, index) => edit.path[index] === step) &&
      // The position of an entry is not a part of it. It stays when the other side gives one as well.
      !(isPosition(edit.path[path.length]) && other.has(key)),
  );
  if (inner.length === 0) return;
  const parts = inner.map(([key, edit]) => {
    edits.delete(key);
    return { path: edit.path.slice(path.length), value: edit.value };
  });
  const held = valueAt(layer(), path) ?? (isEntry(parts[0]?.path[0]) ? [] : undefined);
  const value = parts
    .filter((part) => !isPosition(part.path[0]))
    .reduce<DesignJson | undefined>((whole, part) => editInside(whole, part.path, part.value), held);
  edits.set(pathKey(path), { path, value, added: false });
}

/**
 * One side can edit a part of what the other side sets as a whole: a width in pixels and the whole size, or one fill
 * and all of them. The part is folded into its whole first; apart they would read as two unrelated changes.
 */
export function alignedEdits(before: Side, after: Side): readonly [Edits, Edits] {
  const [insideBefore, insideAfter] = [holders(before.edits), holders(after.edits)];
  const wholes = [
    ...[...after.edits].filter(([key]) => insideBefore.has(key)),
    ...[...before.edits].filter(([key]) => insideAfter.has(key)),
  ].sort(([, a], [, b]) => a.path.length - b.path.length);
  if (wholes.length === 0) return [before.edits, after.edits];
  const old = new Map(before.edits);
  const current = new Map(after.edits);
  for (const [key, { path }] of wholes) {
    if (current.has(key) && !old.has(key)) lift(old, path, current, before.layer);
    else if (old.has(key) && !current.has(key)) lift(current, path, old, after.layer);
  }
  return [old, current];
}
