import { elementName, elementOf } from '../flow/describe';
import type { Flow } from '../flow/flow';
import { nodeOf } from '../flow/flow';
import type { Kit } from '../kit/kit';

/** 새 댓글을 달 자리. 노드가 없으면 흐름 전체다. */
export interface CommentTarget {
  readonly node?: string;
  readonly el?: string;
}

export function sameTarget(a: CommentTarget, b: CommentTarget): boolean {
  return a.node === b.node && a.el === b.el;
}

export function targetExists(flow: Flow, target: CommentTarget): boolean {
  if (target.node === undefined) return true;
  if (nodeOf(flow, target.node) === undefined) return false;
  return target.el === undefined || elementOf(flow.bodies.get(target.node), target.el) !== undefined;
}

export function targetName(flow: Flow, kit: Kit | undefined, target: CommentTarget): string {
  if (target.node === undefined) return '흐름 전체';
  const node = nodeOf(flow, target.node)?.name ?? target.node;
  if (target.el === undefined) return `노드: ${node}`;
  const element = elementOf(flow.bodies.get(target.node), target.el);
  return `요소: ${node} › ${element === undefined ? target.el : elementName(element, kit)}`;
}
