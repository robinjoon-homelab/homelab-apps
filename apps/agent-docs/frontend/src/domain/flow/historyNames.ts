import type { Block } from '../document/block';
import type { DesignObject } from '../document/designBlock';
import { asObjects, asText } from './designValue';
import { blockLayers, layerName, type HistoryLayer } from './historyLayers';

/** Resolves the ids of one revision to the words its reader saw at that time. */
export type HistoryNames = {
  /** The code of the screen a block is, or belongs to. */
  readonly screenCode: (block: Block) => string;
  /** The words for the design id of a block, or the code of a legacy screen. */
  readonly reference: (id: string) => string | undefined;
  readonly layer: (owner: string, id: string) => DesignObject | undefined;
  readonly input: (component: string, prop: string) => string;
};

export function historyNames(blocks: readonly Block[]): HistoryNames {
  const codes = new Map<string, string>();
  const references = new Map<string, string>();
  const designs = new Map<string, DesignObject>();
  const layers = new Map<string, ReadonlyMap<string, HistoryLayer>>();
  let legacyScreen = '';
  for (const block of blocks) {
    if (block.type === 'flowDesign') {
      const id = asText(block.design.id);
      if (id === undefined) continue;
      designs.set(id, block.design);
      const words = [asText(block.design.code), asText(block.design.name)].filter(Boolean).join(' ');
      if (words !== '') references.set(id, words);
    } else if (block.type === 'flowScreen') {
      legacyScreen = block.screenId;
      references.set(block.screenId, `${block.screenId} ${block.name}`.trim());
    }
    if (block.type === 'flowScreen' || block.type === 'flowElement') codes.set(block.id, legacyScreen);
  }
  return {
    screenCode: (block) => {
      if (block.type !== 'flowDesign') return codes.get(block.id) ?? '';
      const { kind, code, screen } = block.design;
      return asText(kind === 'screen' ? code : designs.get(asText(screen) ?? '')?.code) ?? '';
    },
    reference: (id) => references.get(id),
    layer: (owner, id) => {
      const design = designs.get(owner);
      if (design === undefined) return undefined;
      const known = layers.get(owner) ?? blockLayers(design);
      layers.set(owner, known);
      return known.get(id)?.node;
    },
    input: (component, prop) =>
      asText(asObjects(designs.get(component)?.props).find(({ id }) => id === prop)?.name) ?? prop,
  };
}

/** The words for a layer address. An address into a component names the layer of the component. */
export function addressName(names: HistoryNames, address: DesignObject): string {
  const owner = asText(address.owner) ?? '';
  const id = asText(address.node) ?? '';
  const node = names.layer(owner, id);
  return node === undefined ? id : layerName(node);
}
