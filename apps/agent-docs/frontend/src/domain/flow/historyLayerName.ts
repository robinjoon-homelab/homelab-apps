import { isDesignObject, type DesignJson, type DesignObject } from '../document/designBlock';
import { asObject, asObjects, asText } from './designValue';
import { NODE_KINDS, wordFor } from './historyLabels';

export function isLayerNode(value: DesignJson | undefined): value is DesignObject {
  return (
    isDesignObject(value) &&
    typeof value.id === 'string' &&
    typeof value.kind === 'string' &&
    Object.hasOwn(NODE_KINDS, value.kind)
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
