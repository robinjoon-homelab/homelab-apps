import { withoutHash, type Block } from '../document/block';
import { isDesignObject, type DesignJson, type DesignObject } from '../document/designBlock';
import type { DiffRow } from '../document/diffView';
import { asObjects, asText } from './designValue';
import { designChanges, fieldChanges, type HistoryChange } from './historyChanges';
import { sharedFields } from './historyFormats';
import { fieldLabel, wordFor } from './historyLabels';
import { blockLayers, stateParts } from './historyLayers';
import type { HistoryNames } from './historyNames';
import { settledChanges } from './historyOverrides';
import { valueText } from './historyValue';

export type { HistoryChange } from './historyChanges';
export type HistoryFact = { readonly label: string; readonly value: string };

/** What the history shows for one block: its title, then what a reader needs to judge the change. */
export type HistoryBlock = {
  readonly kind: string;
  readonly code: string;
  readonly name: string;
  readonly facts: readonly HistoryFact[];
  readonly changes: readonly HistoryChange[];
  /** Says what the changes leave out, or nothing when they are complete. */
  readonly note: string;
  /** Stored blocks to offer as they are, because the words above cannot tell everything. */
  readonly sources: readonly { readonly label: string; readonly block: Block }[];
};

const KINDS: Record<string, string> = {
  settings: '설정',
  tokens: '토큰',
  component: '공통 부품',
  screen: '화면',
  state: '상태',
  annotation: '주석',
  flowSettings: '구형 설정',
  flowScreen: '구형 화면',
  flowElement: '구형 요소',
};
const FACTS: Record<string, readonly string[]> = {
  settings: ['frame', 'idPrefix', 'nextScreen', 'theme'],
  screen: ['entry', 'description', 'frame'],
  state: ['screen', 'entry', 'description'],
  annotation: ['screen', 'state', 'target', 'description', 'actions'],
  flowSettings: ['frame', 'idPrefix', 'nextScreen'],
  flowScreen: ['entry', 'desc', 'frame'],
  flowElement: ['kind', 'value', 'items', 'date', 'desc', 'actions', 'states'],
};
const NO_CHANGES = '항목별로 보여 줄 차이가 없습니다. 저장된 원문을 비교하세요.';
const NEW_FORMAT =
  '형식이 바뀐 블록이라 겹침 순서나 모양처럼 여기에 나오지 않은 차이가 있을 수 있습니다. 나머지는 원문에서 확인하세요.';
/** Without this field a block of the kind cannot be read; only its source tells what it holds. */
const REQUIRED: Record<string, (design: DesignObject) => boolean> = {
  screen: ({ root, frame }) => isDesignObject(root) || frame === 'note',
  component: ({ root }) => isDesignObject(root),
  state: ({ changes }) => Array.isArray(changes),
  tokens: ({ entries }) => Array.isArray(entries),
};

function stored(block: Block): { readonly kind: string; readonly fields: DesignObject } {
  if (block.type === 'flowDesign') return { kind: asText(block.design.kind) ?? '', fields: block.design };
  const fields = withoutHash(block) as Exclude<Block, { type: 'flowDesign' }>;
  return {
    kind: fields.type,
    fields: Object.fromEntries(
      Object.entries(fields as DesignObject).filter(([key]) => key !== 'id' && key !== 'type'),
    ),
  };
}

function readable(block: Block): boolean {
  const { kind, fields } = stored(block);
  return Object.hasOwn(KINDS, kind) && (REQUIRED[kind]?.(fields) ?? true);
}

function nameOf(block: Block): string {
  if (block.type === 'flowElement') return block.label;
  return block.type === 'flowDesign'
    ? (asText(block.design.name) ?? '')
    : block.type === 'flowScreen'
      ? block.name
      : '';
}

/** The fields a state leaves different from its screen. A field edited twice counts once. */
function screenEdits(state: DesignObject): readonly unknown[] {
  const settled = settledChanges(stateParts(state).changes, asText(state.id) ?? '');
  return [...settled.values()].flatMap(({ edits }) => [...edits.values()].filter(({ added }) => !added));
}

function counted(kind: string, fields: DesignObject): readonly (readonly [string, readonly unknown[]])[] {
  const layers = [...blockLayers(fields).keys()];
  if (kind === 'screen') return [['레이어', layers]];
  if (kind === 'state')
    return [
      ['화면에서 바꾸는 항목', screenEdits(fields)],
      ['넣은 레이어', layers],
    ];
  if (kind === 'component')
    return [
      ['레이어', layers],
      ['속성', asObjects(fields.props)],
      ['변형', asObjects(fields.variants)],
    ];
  if (kind === 'tokens')
    return [
      ['토큰', asObjects(fields.entries)],
      ['공유 스타일', asObjects(fields.styles)],
    ];
  return [];
}

function isBlank(value: DesignJson | undefined): boolean {
  if (typeof value === 'string') return value.trim() === '';
  return value === undefined || value === null || (Array.isArray(value) && value.length === 0);
}

function factsOf(block: Block, names: HistoryNames): readonly HistoryFact[] {
  const { kind, fields } = stored(block);
  return [
    ...(FACTS[kind] ?? []).flatMap((field) => {
      const path = [kind, field];
      return isBlank(fields[field])
        ? []
        : [{ label: fieldLabel(path), value: valueText(fields[field], path, names) }];
    }),
    ...counted(kind, fields).flatMap(([label, items]) =>
      items.length === 0 ? [] : [{ label, value: `${items.length}개` }],
    ),
  ];
}

/** A converted block keeps its id. It is compared by meaning, and its new format is named once. */
function formatChanges(before: Block, after: Block, was: HistoryNames, now: HistoryNames): HistoryChange[] {
  const old = stored(before);
  const current = stored(after);
  const word = (kind: string) => wordFor(KINDS, kind) ?? kind;
  const format = { layer: '', field: '블록 종류', before: word(old.kind), after: word(current.kind) };
  const shared = sharedFields(
    { ...old, block: before, names: was },
    { ...current, block: after, names: now },
  );
  if (shared === undefined) return [format];
  return [format, ...fieldChanges(shared.kind, shared.before, shared.after, was, now)];
}

function changesOf(before: Block, after: Block, was: HistoryNames, now: HistoryNames) {
  const old = stored(before);
  const current = stored(after);
  if (old.kind !== current.kind) return formatChanges(before, after, was, now);
  return after.type === 'flowDesign'
    ? designChanges(old.fields, current.fields, was, now)
    : fieldChanges(current.kind, old.fields, current.fields, was, now);
}

/** Describes a row of the comparison. `was` and `now` name the ids of the earlier and the later revision. */
export function describeBlock(row: DiffRow, was: HistoryNames, now: HistoryNames): HistoryBlock {
  const { block, marker, before } = row;
  const names = marker === 'removed' ? was : now;
  const { kind } = stored(block);
  const title = {
    kind: wordFor(KINDS, kind) ?? `알 수 없는 종류 ${kind}`.trim(),
    code: names.screenCode(block),
    name: nameOf(block),
  };
  const nothing = { ...title, facts: [], changes: [], note: '', sources: [] };
  if (marker === 'modified' && before !== null) {
    const sides = [
      { label: '이전 원문', block: before },
      { label: '바뀐 원문', block },
    ];
    if (!readable(before) || !readable(block)) return { ...nothing, note: NO_CHANGES, sources: sides };
    const changes = changesOf(before, block, was, now);
    const note = stored(before).kind !== kind ? NEW_FORMAT : changes.length === 0 ? NO_CHANGES : '';
    return { ...nothing, changes, note, sources: note === '' ? [] : sides };
  }
  if (!readable(block)) return { ...nothing, sources: [{ label: '원문', block }] };
  return marker === 'added' || marker === 'removed' ? { ...nothing, facts: factsOf(block, names) } : nothing;
}

export function blockSource(block: Block): string {
  return JSON.stringify(block.type === 'flowDesign' ? block.design : withoutHash(block), null, 2);
}
