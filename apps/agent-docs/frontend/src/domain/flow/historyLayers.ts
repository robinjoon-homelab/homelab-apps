import { isDesignObject, type DesignJson, type DesignObject } from '../document/designBlock';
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

function held(node: DesignObject): { readonly place: string; readonly nodes: readonly DesignObject[] }[] {
  return [
    { place: 'source', nodes: isDesignObject(node.source) ? [node.source] : [] },
    ...CHILD_LISTS.map((place) => ({ place, nodes: asObjects(node[place]) })),
    ...Object.entries(asObject(node.slots)).map(([prop, nodes]) => ({
      place: `slots.${prop}`,
      nodes: asObjects(nodes),
    })),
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

/** A screen and a component own one tree. A state owns only the layers it inserts. */
export function blockLayers(design: DesignObject): Map<string, HistoryLayer> {
  if (isDesignObject(design.root)) return layersFrom([design.root]);
  return layersFrom(
    asObjects(design.changes).flatMap(({ op, node }) =>
      op === 'insert' && isDesignObject(node) ? [node] : [],
    ),
  );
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
