import { isDesignObject, type DesignJson, type DesignObject } from '../document/designBlock';
import { designAddress } from './designAddress';
import { applyNodeChange } from './designChanges';
import { asObject, asObjects, asText } from './designValue';
import { NODE_KINDS, wordFor } from './historyLabels';

/** One stored layer of a block, in drawing order. `place` is the field of the parent that holds it. */
export type HistoryLayer = {
  readonly id: string;
  readonly node: DesignObject;
  readonly parent: HistoryLayer | null;
  readonly place: string;
};

const CHILD_LISTS = ['children', 'operands', 'fallback', 'template'];
/** Fields that hold other layers. They are compared layer by layer, not as values of their parent. */
export const LAYER_FIELDS: readonly string[] = ['source', 'slots', ...CHILD_LISTS];

export function isLayerNode(value: DesignJson | undefined): value is DesignObject {
  return (
    isDesignObject(value) &&
    typeof value.id === 'string' &&
    typeof value.kind === 'string' &&
    Object.hasOwn(NODE_KINDS, value.kind)
  );
}

type Held = { readonly place: string; readonly nodes: readonly DesignObject[] };

/** The layers slot changes put in place. A later assignment of the same slot replaces the earlier one. */
function assignedLayers(changes: readonly DesignObject[]): Held[] {
  const slots = new Map<string, Held>();
  for (const { op, target, prop, assignment } of changes) {
    if (op !== 'slot') continue;
    const place = `slots.${asText(prop) ?? ''}`;
    slots.set(JSON.stringify([target ?? null, place]), {
      place,
      nodes: asObjects(asObject(assignment).children),
    });
  }
  return [...slots.values()];
}

function held(node: DesignObject): Held[] {
  return [
    { place: 'source', nodes: isDesignObject(node.source) ? [node.source] : [] },
    ...CHILD_LISTS.map((place) => ({ place, nodes: asObjects(node[place]) })),
    ...Object.entries(asObject(node.slots)).map(([prop, nodes]) => ({
      place: `slots.${prop}`,
      nodes: asObjects(nodes),
    })),
    ...assignedLayers(asObjects(node.overrides)),
  ];
}

function layersFrom(roots: readonly DesignObject[]): Map<string, HistoryLayer> {
  const layers = new Map<string, HistoryLayer>();
  // A work list instead of recursion: the nesting depth of stored designs is not under our control.
  const waiting = [...roots]
    .reverse()
    .map((node): Omit<HistoryLayer, 'id'> => ({ node, parent: null, place: 'root' }));
  for (let next = waiting.pop(); next !== undefined; next = waiting.pop()) {
    const stored = asText(next.node.id) ?? '';
    let id = stored;
    for (let copy = 2; layers.has(id); copy++) id = `${stored}#${copy}`;
    const layer = { ...next, id };
    layers.set(id, layer);
    const children = held(next.node).flatMap(({ place, nodes }) =>
      nodes.map((node) => ({ node, parent: layer, place })),
    );
    for (const child of children.reverse()) waiting.push(child);
  }
  return layers;
}

function withEdits(value: DesignJson, edits: ReadonlyMap<string, readonly DesignObject[]>): DesignJson {
  if (Array.isArray(value)) return (value as readonly DesignJson[]).map((item) => withEdits(item, edits));
  if (!isDesignObject(value)) return value;
  const own = isLayerNode(value) ? (edits.get(asText(value.id) ?? '') ?? []) : [];
  const node = own.reduce((current, change) => applyNodeChange(current, change, (item) => item), value);
  return Object.fromEntries(Object.entries(node).map(([key, item]) => [key, withEdits(item, edits)]));
}

/**
 * Splits a state into the layers it adds and the changes it makes to its screen. The editor also records an edit of an
 * added layer as a change of the state; it belongs to that layer, which has no value on the screen to compare with.
 */
export function stateParts(state: DesignObject): {
  readonly layers: readonly DesignObject[];
  readonly changes: readonly DesignObject[];
} {
  const all = asObjects(state.changes);
  const added = [
    ...all.flatMap(({ op, node }) => (op === 'insert' && isDesignObject(node) ? [node] : [])),
    ...assignedLayers(all).flatMap(({ nodes }) => nodes),
  ];
  const ids = layersFrom(added);
  const edits = new Map<string, DesignObject[]>();
  const changes = all.filter((change) => {
    const address = designAddress(change.target);
    const structural = change.op === 'insert' || change.op === 'move' || change.op === 'slot';
    if (structural || address === undefined || address.owner !== state.id) return true;
    if (address.via || !ids.has(address.node)) return true;
    edits.set(address.node, [...(edits.get(address.node) ?? []), change]);
    return false;
  });
  const layers = edits.size === 0 ? added : added.map((node) => asObject(withEdits(node, edits)));
  return { layers, changes };
}

/** A screen and a component own one tree. A state owns only the layers it adds. */
export function blockLayers(design: DesignObject): Map<string, HistoryLayer> {
  return layersFrom(isDesignObject(design.root) ? [design.root] : stateParts(design).layers);
}

function plainText(text: DesignJson | undefined): string {
  if (typeof text === 'string') return text;
  const source = asObject(text);
  return [...asObjects(source.paragraphs).flatMap((part) => asObjects(part.runs)), ...asObjects(source.runs)]
    .map((run) => asText(run.text) ?? '')
    .join('');
}

/** The name a person knows a layer by: its own name first, then the words it shows. */
export function layerName(node: DesignObject): string {
  const candidates = [
    asText(node.name),
    asText(node.alias),
    asText(node.accessibleName),
    plainText(node.text).trim().slice(0, 36),
    asText(asObject(node.library).text),
    asText(asObject(node.inputs).label),
    wordFor(NODE_KINDS, asText(node.kind) ?? ''),
    asText(node.id),
  ];
  return candidates.find((candidate) => candidate !== undefined && candidate.trim() !== '') ?? '레이어';
}
