import type { Body, Flow, FlowElement, FlowNode, PartUse, Transition } from '../domain/flow/flow';

export function transition(
  id: string,
  to: string,
  extra: Partial<Omit<Transition, 'id' | 'to'>> = {},
): Transition {
  return { id, to, by: 'USER', label: id, on: 'NEXT', open: 'PAGE', ...extra };
}

export function node(
  id: string,
  kind: FlowNode['kind'],
  go: readonly Transition[] = [],
  extra: Partial<FlowNode> = {},
): FlowNode {
  return { id, kind, name: id, purpose: '', content: 'NONE', needs: [], skips: [], go, ...extra };
}

export function part(el: string, id: string, extra: Partial<PartUse> = {}): PartUse {
  return {
    type: 'part',
    el,
    part: id,
    state: 'DEFAULT',
    inputs: {},
    slots: {},
    go: [],
    repeat: false,
    hidden: false,
    ...extra,
  };
}

export function body(elements: readonly FlowElement[], parts = 1, pieces = 0): Body {
  return { elements, parts, pieces };
}

export function flow(
  nodes: readonly FlowNode[],
  bodies: Readonly<Record<string, Body>> = {},
  extra: Partial<Flow> = {},
): Flow {
  return {
    id: 'flow-1',
    space: { slug: 'memo', name: '메모' },
    path: 'notes',
    title: '메모',
    version: 3,
    latest: 3,
    stage: 'COMPLETE',
    release: 1,
    frame: 'PHONE',
    gaps: [],
    remaining: [],
    violations: [],
    warnings: [],
    nodes,
    bodies: new Map(Object.entries(bodies)),
    ...extra,
  };
}

/** 목록에서 만들기 양식과 삭제 확인 팝업으로 이어지는 흐름. */
export const memoFlow = flow([
  node('start', 'START', [transition('open', 'signed-in', { by: 'SYSTEM' })]),
  node('signed-in', 'DECISION', [
    transition('yes', 'list', { by: 'SYSTEM', on: 'SUCCESS' }),
    transition('no', 'end', { by: 'SYSTEM', on: 'OTHERWISE' }),
  ]),
  node('list', 'SCREEN', [
    transition('write', 'form'),
    transition('ask', 'confirm', { open: 'POPUP' }),
    transition('ask-limit', 'can-delete', { open: 'SHEET' }),
    transition('leave', 'end', { open: 'CLOSE' }),
    transition('lost', 'nowhere'),
  ]),
  node('list-empty', 'STATE', [transition('first', 'form')], { screen: 'list', state: 'EMPTY' }),
  node('form', 'SCREEN', [transition('submit', 'saving', { open: 'IN_PLACE' }), transition('back', 'list')]),
  node('saving', 'STATE', [transition('send', 'save', { by: 'SYSTEM' })], {
    screen: 'form',
    state: 'SUBMITTING',
  }),
  node('save', 'PROCESS', [
    transition('saved', 'list', { by: 'SYSTEM', on: 'SUCCESS' }),
    transition('failed', 'form', { by: 'SYSTEM', on: 'FAILURE' }),
  ]),
  node('confirm', 'SCREEN', [
    transition('delete', 'confirm-busy', { open: 'IN_PLACE' }),
    transition('keep', 'list', { open: 'CLOSE' }),
  ]),
  node('confirm-busy', 'STATE', [transition('deleted', 'list-empty', { by: 'SYSTEM', open: 'CLOSE' })], {
    screen: 'confirm',
    state: 'SUBMITTING',
  }),
  node('can-delete', 'DECISION', [
    transition('allowed', 'limit', { by: 'SYSTEM', on: 'SUCCESS' }),
    transition('refused', 'list-empty', { by: 'SYSTEM', on: 'OTHERWISE' }),
  ]),
  node('limit', 'SCREEN', [transition('close', 'list', { open: 'CLOSE' })]),
  node('end', 'END'),
]);
