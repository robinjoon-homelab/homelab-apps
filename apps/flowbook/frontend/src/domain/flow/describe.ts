import type { Kit } from '../kit/kit';
import { partOf } from '../kit/kit';
import type { Body, Flow, FlowElement, FlowNode, Transition } from './flow';
import { shownElements, usableTransitions } from './flow';

/** 요소를 사람이 알아볼 이름. 부품 이름과 처음으로 보이는 글자다. */
export function elementName(element: FlowElement, kit: Kit | undefined): string {
  if (element.type === 'exception') return '직접 그린 요소';
  const part = partOf(kit, element.part);
  const text = part?.inputs
    .filter((input) => input.type === 'TEXT')
    .map((input) => element.inputs[input.name])
    .find((value) => typeof value === 'string' && value.trim() !== '');
  const name = part?.name ?? element.part;
  return typeof text === 'string' ? `${name} ‘${text}’` : name;
}

export function elementOf(body: Body | undefined, el: string | undefined): FlowElement | undefined {
  if (body === undefined || el === undefined) return undefined;
  return shownElements(body).find((element) => element.el === el);
}

/** 이 요소를 누르면 일어나는 이동. 비활성이거나 처리 중인 부품은 눌러도 움직이지 않는다. */
export function transitionsOf(flow: Flow, node: FlowNode, element: FlowElement): readonly Transition[] {
  if (element.type === 'part' && (element.state === 'DISABLED' || element.state === 'BUSY')) return [];
  const usable = usableTransitions(flow, node);
  return element.go
    .map((id) => usable.find((transition) => transition.id === id))
    .filter((transition) => transition !== undefined && transition.by === 'USER') as readonly Transition[];
}

/** 화면의 요소를 눌러서는 갈 수 없는 이동. 저절로 일어나거나, 아직 어느 요소에도 잇지 않았다. */
export function unpressedTransitions(
  flow: Flow,
  node: FlowNode,
  body: Body | undefined,
): readonly Transition[] {
  const pressed = new Set(
    body === undefined
      ? []
      : shownElements(body).flatMap((element) => transitionsOf(flow, node, element).map(({ id }) => id)),
  );
  return node.go.filter((transition) => !pressed.has(transition.id));
}
