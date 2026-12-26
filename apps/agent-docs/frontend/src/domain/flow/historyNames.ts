import type { Block } from '../document/block';
import type { DesignJson, DesignObject } from '../document/designBlock';
import { asObjects, asText } from './designValue';
import { blockLayers, layerName, type HistoryLayer } from './historyLayers';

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

export function historyNames(blocks: readonly Block[]): HistoryNames {
  const codes = new Map<string, string>();
  const references = new Map<string, string>();
  const designs = new Map<string, DesignObject>();
  const layers = new Map<string, ReadonlyMap<string, HistoryLayer>>();
  const elements = new Map<string, { id: string; name: string }[]>();
  let legacyScreen = { id: '', code: '' };
  for (const block of blocks) {
    if (block.type === 'flowDesign') {
      const id = asText(block.design.id);
      if (id === undefined) continue;
      designs.set(id, block.design);
      const words = [asText(block.design.code), asText(block.design.name)].filter(Boolean).join(' ');
      if (words !== '') references.set(id, words);
      const code = asText(block.design.code);
      if (code !== undefined) references.set(code, words);
    } else if (block.type === 'flowScreen') {
      legacyScreen = { id: block.id, code: block.screenId };
      references.set(block.screenId, `${block.screenId} ${block.name}`.trim());
    }
    if (block.type === 'flowElement') {
      const drawn = elements.get(legacyScreen.id) ?? [];
      drawn.push({ id: block.id, name: block.label });
      elements.set(legacyScreen.id, drawn);
    }
    if (block.type === 'flowScreen' || block.type === 'flowElement') codes.set(block.id, legacyScreen.code);
  }
  return {
    screenCode: (block) => {
      if (block.type !== 'flowDesign') return codes.get(block.id) ?? '';
      const { kind, code, screen } = block.design;
      return asText(kind === 'screen' ? code : designs.get(asText(screen) ?? '')?.code) ?? '';
    },
    reference: (id) => references.get(id),
    design: (id) => designs.get(id),
    layer: (owner, id) => {
      const design = designs.get(owner);
      if (design === undefined) return undefined;
      const known = layers.get(owner) ?? blockLayers(design);
      layers.set(owner, known);
      return known.get(id)?.node;
    },
    input: (component, prop) =>
      asText(asObjects(designs.get(component)?.props).find(({ id }) => id === prop)?.name) ?? prop,
    elements: (screen) => elements.get(screen) ?? [],
  };
}

/** The words for a layer address, starting with the instances and list entries that lead to the layer. */
export function addressName(names: HistoryNames, address: DesignObject): string {
  const name = (owner: DesignJson | undefined, id: DesignJson | undefined) => {
    const node = names.layer(asText(owner) ?? '', asText(id) ?? '');
    return node === undefined ? (asText(id) ?? '') : layerName(node);
  };
  const via = asObjects(address.via).map((hop) => asText(hop.itemKey) ?? name(hop.owner, hop.instance));
  return [...via, name(address.owner, address.node)].join(' › ');
}
