import type { Block } from '../document/block';
import type { DesignJson, DesignObject } from '../document/designBlock';
import { asNumber, asObject, asObjects, asText } from './designValue';
import { wireAppearance, wireKind } from './editDesignProperties';
import { valueLabel } from './historyLabels';
import { blockLayers } from './historyLayers';
import type { HistoryNames } from './historyNames';
import { valueText } from './historyValue';

/** A legacy block and the design block it was converted to keep one storage id. */
const PAIRS: Record<string, string> = {
  settings: 'flowSettings',
  screen: 'flowScreen',
  annotation: 'flowElement',
};

function frameFields(frame: DesignJson | undefined): DesignObject {
  const { width, height } = asObject(frame);
  if (width === undefined && height === undefined)
    return { frame: frame ?? null, frameW: null, frameH: null };
  return { frame: 'custom', frameW: width ?? null, frameH: height ?? null };
}

function actionFields(action: DesignObject, names: HistoryNames): DesignObject {
  const { when, to, mode } = action;
  const { screen, state } = asObject(to);
  const code = (id: DesignJson | undefined) => {
    const missing = asText(asObject(id).unresolvedName);
    return missing ?? asText(names.design(asText(id) ?? '')?.code) ?? asText(id) ?? '';
  };
  const words = [code(screen), ...(state === undefined ? [] : [valueText(state, ['state'], names)])];
  return { when: when ?? '', to: to === undefined ? null : words.join(' '), mode: mode ?? '' };
}

/** The converted element is an annotation for its words and a layer of the screen for its looks. */
function elementFields(annotation: DesignObject, names: HistoryNames): DesignObject {
  const target = asObject(annotation.target);
  const layer = names.layer(asText(target.owner) ?? '', asText(target.node) ?? '');
  const words: DesignObject = {
    label: annotation.name ?? '',
    desc: annotation.description ?? '',
    annotated: annotation.enabled !== false,
    actions: asObjects(annotation.actions).map((action) => actionFields(action, names)),
    states: annotation.legacyStateNames ?? [],
  };
  if (layer === undefined) return words;
  const kind = wireKind(layer);
  const looks: DesignObject = kind
    ? wireAppearance(kind, asObject(layer.inputs), '')
    : {
        kind: valueLabel(['kind'], asText(layer.kind) ?? '') ?? null,
        value: asText(asObject(layer.library).text) ?? asText(layer.text) ?? '',
      };
  const start = (axis: 'x' | 'y') => asObject(asObject(asObject(layer.position)[axis])).start ?? null;
  const length = (axis: 'x' | 'y') => {
    const size = asObject(asObject(layer.size)[axis]);
    const fixed = size.mode === 'fixed' ? asNumber(size.px) : undefined;
    return fixed ?? (size.mode === undefined ? null : valueText(size, ['size', axis], names));
  };
  return {
    ...looks,
    ...words,
    x: start('x'),
    y: start('y'),
    w: length('x'),
    h: length('y'),
    pinned: layer.locked === true,
    group: layer.group ?? null,
  };
}

/** The layers below the canvas. An element of a legacy screen became one of them, wherever it was moved since. */
function screenLayers(screen: DesignObject): DesignObject[] {
  return [...blockLayers(screen).values()].flatMap(({ id, node, parent }) =>
    parent === null ? [] : [{ id, name: asText(node.name) ?? '', nested: parent.parent !== null }],
  );
}

/** The same rows on both sides: by one name, since a new name is listed with the element itself, and without the inner layers a legacy screen cannot have. */
function sharedElements(
  rows: readonly DesignObject[],
  others: readonly DesignObject[],
  names: ReadonlyMap<DesignJson | undefined, DesignJson | undefined>,
): DesignObject[] {
  const known = new Set(others.map(({ id }) => id));
  return rows
    .filter(({ id, nested }) => nested !== true || known.has(id))
    .map(({ id }) => ({ id: id ?? '', name: names.get(id) ?? '이름 없음' }));
}

function legacyFields(kind: string, fields: DesignObject, block: Block, names: HistoryNames): DesignObject {
  switch (kind) {
    case 'flowScreen': {
      const custom = fields.frame === 'custom';
      const size: DesignObject = custom ? {} : { frameW: null, frameH: null };
      return { ...fields, ...size, elements: names.elements(block.id).map((element) => ({ ...element })) };
    }
    case 'settings': {
      const { frame, idPrefix, nextScreen, theme } = fields;
      return {
        frame: frame ?? null,
        idPrefix: idPrefix ?? '',
        nextScreen: nextScreen ?? null,
        ...(theme === undefined ? {} : { theme }),
      };
    }
    case 'screen':
      return {
        screenId: fields.code ?? '',
        name: fields.name ?? '',
        entry: fields.entry ?? '',
        desc: fields.description ?? '',
        ...frameFields(fields.frame),
        elements: screenLayers(fields),
        ...(fields.themeMode === undefined ? {} : { themeMode: fields.themeMode }),
      };
    case 'annotation':
      return elementFields(fields, names);
    default:
      return fields;
  }
}

type Side = {
  readonly block: Block;
  readonly kind: string;
  readonly fields: DesignObject;
  readonly names: HistoryNames;
};

/**
 * Both sides in the fields of the legacy format, so that a converted block is compared by meaning and not by where each
 * format keeps a value. Nothing when the two kinds do not stand for the same thing.
 */
export function sharedFields(
  before: Side,
  after: Side,
): { readonly kind: string; readonly before: DesignObject; readonly after: DesignObject } | undefined {
  const legacy = PAIRS[before.kind] === after.kind ? after.kind : before.kind;
  if (PAIRS[after.kind] !== legacy && PAIRS[before.kind] !== legacy) return undefined;
  const read = ({ block, kind, fields, names }: Side) => legacyFields(kind, fields, block, names);
  const [old, current] = [read(before), read(after)];
  // One format writes nothing where the other writes null, and neither means a value.
  const empty = Object.fromEntries([...Object.keys(old), ...Object.keys(current)].map((key) => [key, null]));
  const [drawn, redrawn] = [asObjects(old.elements), asObjects(current.elements)];
  const named = [...drawn, ...redrawn].filter(({ name }) => name !== '');
  const names = new Map(named.map(({ id, name }) => [id, name]));
  const elements = (own: readonly DesignObject[], other: readonly DesignObject[]): DesignObject =>
    legacy === 'flowScreen' ? { elements: sharedElements(own, other, names) } : {};
  return {
    kind: legacy,
    before: { ...empty, ...old, ...elements(drawn, redrawn) },
    after: { ...empty, ...current, ...elements(redrawn, drawn) },
  };
}
