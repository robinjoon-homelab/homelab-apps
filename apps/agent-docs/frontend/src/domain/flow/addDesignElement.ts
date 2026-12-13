import type { FlowElementBlock, FlowKind } from '../document/block';
import type { DesignObject, FlowDesignBlock } from '../document/designBlock';
import type { DesignAddress } from './designAddress';
import { newElement, placeElement, type Rect } from './flow';
import { object, sourceBlock, stringValue } from './editDesign';
import { addDesignChild } from './editDesignStructure';
import { designTheme } from './editDesignTheme';
import templates from './wireComponentTemplates.json';

// These portable definitions are the same as LegacyWireComponents.definition used for migration.
// An existing document's definition always wins, including user edits to its original.
export function ensureWireComponent(
  blocks: readonly FlowDesignBlock[],
  kind: FlowKind,
  allocate: () => string,
) {
  const design: DesignObject = templates[kind] as DesignObject;
  const existing = sourceBlock(blocks, stringValue(design.id));
  if (existing && existing.design.kind !== 'component') throw Error('같은 ID를 사용하는 블록이 있습니다.');
  return existing ? blocks : [...blocks, { id: allocate(), type: 'flowDesign' as const, design }];
}

export function wireInputs(e: FlowElementBlock): DesignObject {
  return {
    label: e.label,
    value: e.value,
    ...(e.look ? { look: e.look } : {}),
    ...(e.items
      ? { items: e.items.map((text, index) => ({ itemKey: 'row-' + String(index), fields: { text } })) }
      : {}),
    ...(e.kind === 'path' ? { dateLayout: 'undated' } : {}),
  };
}

export type LibraryElement = {
  label: string;
  height: number;
  library: { component: string; props?: DesignObject; text?: string };
};

function elementDefinition(
  kind: FlowKind | LibraryElement,
  id: string,
  frame: { width: number; height: number },
  after?: Rect,
): { rect: Rect; label: string; annotated: boolean; node: DesignObject } {
  if (typeof kind === 'string') {
    const e = newElement(id, kind, frame.width, frame.height, after);
    return {
      rect: e,
      label: e.label,
      annotated: e.annotated,
      node: { kind: 'instance', component: 'wire:' + kind, inputs: wireInputs(e) },
    };
  }
  const { component, props, text } = kind.library;
  return {
    rect: placeElement(frame.width, frame.height, { w: 354, h: kind.height }, after),
    label: kind.label,
    annotated: true,
    node: {
      kind: 'box',
      layout: { mode: 'column' },
      children: [],
      library: { component, ...(props && { props }), ...(text !== undefined && { text }) },
    },
  };
}

export function addDesignElement(
  blocks: readonly FlowDesignBlock[],
  scope: { screen: string; state?: string; container?: DesignAddress },
  kind: FlowKind | LibraryElement,
  frame: { width: number; height: number },
  after: Rect | undefined,
  allocate: () => string,
) {
  const screen = sourceBlock(blocks, scope.screen, 'screen');
  const root = object(screen?.design.root);
  if (!root || root.kind !== 'box') throw Error('요소를 넣을 수 있는 디자인 화면을 선택하세요.');
  if (typeof kind !== 'string' && !designTheme(blocks))
    throw Error('공통 부품을 추가하려면 문서 전체 테마를 선택하세요.');
  const bs = typeof kind === 'string' ? ensureWireComponent(blocks, kind, allocate) : blocks;
  const id = allocate();
  const { rect, label, annotated, node } = elementDefinition(kind, id, frame, after);
  const owner = scope.state ?? scope.screen;
  const target = { owner, node: id };
  const element: DesignObject = {
    id,
    ...node,
    name: label,
    accessibleName: label,
    size: {
      x: scope.container ? { mode: 'fill' } : { mode: 'fixed', px: rect.w },
      y: { mode: 'fixed', px: rect.h },
    },
    ...(scope.container
      ? {}
      : { position: { mode: 'absolute', x: { start: rect.x }, y: { start: rect.y } } }),
  };
  const next = addDesignChild(
    bs,
    scope.screen,
    scope.state,
    scope.container ?? { owner: scope.screen, node: stringValue(root.id) },
    element,
  );
  const annotation: FlowDesignBlock = {
    type: 'flowDesign',
    id,
    design: {
      id,
      kind: 'annotation',
      screen: scope.screen,
      ...(scope.state ? { state: scope.state } : {}),
      name: label,
      description: '',
      enabled: annotated,
      target,
    },
  };
  return { blocks: [...next, annotation], target };
}
