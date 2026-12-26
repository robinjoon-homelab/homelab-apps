import type { Block } from '../document/block';
import type { DesignObject } from '../document/designBlock';
import { asObjects, asText } from './designValue';
import { blockLayers, type HistoryLayer } from './historyLayers';
import type { HistoryNames } from './historyValue';

export type { HistoryNames } from './historyValue';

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
