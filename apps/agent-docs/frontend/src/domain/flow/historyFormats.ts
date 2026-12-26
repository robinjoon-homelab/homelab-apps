import type { Block } from '../document/block';
import type { DesignJson, DesignObject } from '../document/designBlock';
import { asNumber, asObject, asObjects, asText } from './designValue';
import { wireAppearance, wireKind } from './editDesignProperties';
import { valueLabel } from './historyLabels';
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
    : { kind: valueLabel(['kind'], asText(layer.kind) ?? '') ?? null };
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

function legacyFields(kind: string, fields: DesignObject, block: Block, names: HistoryNames): DesignObject {
  switch (kind) {
    case 'flowScreen': {
      const custom = fields.frame === 'custom';
      const size: DesignObject = custom ? {} : { frameW: null, frameH: null };
      return { ...fields, ...size, elements: names.elements(block.id) };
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
        elements: asObjects(asObject(fields.root).children).length,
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
  return { kind: legacy, before: read(before), after: read(after) };
}
