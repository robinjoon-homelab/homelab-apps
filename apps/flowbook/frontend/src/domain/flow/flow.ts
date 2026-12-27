import type { InputValue, PartState } from '../kit/kit';

export type NodeKind = 'START' | 'SCREEN' | 'STATE' | 'DECISION' | 'PROCESS' | 'EXTERNAL' | 'END';
export type ScreenContent = 'LIST' | 'DETAIL' | 'FORM' | 'NONE';
export type StateKind =
  'LOADING' | 'EMPTY' | 'FAILED' | 'INPUT_ERROR' | 'SUBMITTING' | 'SUBMIT_FAILED' | 'OTHER';
export type Trigger = 'USER' | 'SYSTEM' | 'TIME' | 'EXTERNAL';
export type Outcome = 'NEXT' | 'SUCCESS' | 'FAILURE' | 'NONE' | 'DENIED' | 'CANCELLED' | 'OTHERWISE';
export type Opening = 'PAGE' | 'IN_PLACE' | 'SHEET' | 'POPUP' | 'CLOSE' | 'NEW_WINDOW';
export type Stage = 'DESIGN' | 'SCREENS' | 'COMPLETE';
export type Frame = 'PHONE' | 'TABLET' | 'DESKTOP';

export const frameSizes: Readonly<Record<Frame, { readonly width: number; readonly height: number }>> = {
  PHONE: { width: 390, height: 844 },
  TABLET: { width: 834, height: 1112 },
  DESKTOP: { width: 1280, height: 800 },
};

export interface Transition {
  readonly id: string;
  readonly to: string;
  readonly by: Trigger;
  readonly label: string;
  readonly on: Outcome;
  readonly condition?: string;
  readonly open: Opening;
}

export interface Skip {
  readonly rule: string;
  readonly reason: string;
}

export interface FlowNode {
  readonly id: string;
  readonly kind: NodeKind;
  readonly name: string;
  readonly purpose: string;
  readonly content: ScreenContent;
  /** 상태만 갖는 값. 주인 화면의 ID다. */
  readonly screen?: string;
  readonly state?: StateKind;
  readonly frame?: Frame;
  readonly needs: readonly string[];
  readonly skips: readonly Skip[];
  readonly go: readonly Transition[];
}

export interface Finding {
  readonly rule: string;
  /** 바깥에서 안쪽 순서로 적은 ID. 흐름 전체에 해당하면 비어 있다. */
  readonly at: readonly string[];
  readonly values: readonly string[];
}

export type PieceKind = 'TEXT' | 'ICON' | 'IMAGE' | 'SHAPE' | 'VECTOR' | 'BOX';

export interface Piece {
  readonly kind: string;
  readonly content: string;
}

interface Placed {
  readonly el: string;
  readonly go: readonly string[];
  readonly hidden: boolean;
}

export interface PartUse extends Placed {
  readonly type: 'part';
  readonly part: string;
  readonly state: PartState;
  readonly inputs: Readonly<Record<string, InputValue>>;
  readonly slots: Readonly<Record<string, readonly FlowElement[]>>;
  /** 조작하는 부품인데 이동이 없는 이유. */
  readonly stay?: string;
  readonly repeat: boolean;
}

export interface Exemption extends Placed {
  readonly type: 'exception';
  readonly reason: string;
  /** 쓸 수 있는지 살펴본 부품. */
  readonly tried: readonly string[];
  readonly pieces: readonly Piece[];
}

export type FlowElement = PartUse | Exemption;

export interface Body {
  /** 맨 위 요소들. 위에서 아래로 차례대로 놓는다. */
  readonly elements: readonly FlowElement[];
  /** 예외 비율 규칙이 센 값이다. 화면에서 다시 세지 않는다. */
  readonly parts: number;
  readonly pieces: number;
}

export interface Flow {
  readonly id: string;
  readonly space: { readonly slug: string; readonly name: string };
  readonly path: string;
  readonly title: string;
  readonly version: number;
  readonly latest: number;
  readonly stage: Stage;
  /** 이 흐름이 쓰는 디자인 시스템 버전. */
  readonly release?: number;
  readonly frame: Frame;
  readonly gaps: readonly Finding[];
  readonly remaining: readonly Finding[];
  readonly violations: readonly Finding[];
  readonly warnings: readonly Finding[];
  readonly nodes: readonly FlowNode[];
  readonly bodies: ReadonlyMap<string, Body>;
}

export interface FlowVersion {
  readonly version: number;
  readonly summary: string;
  readonly by?: { readonly login: string; readonly client?: string };
  readonly at: string;
}

export function nodeOf(flow: Flow, id: string | undefined): FlowNode | undefined {
  return id === undefined ? undefined : flow.nodes.find((node) => node.id === id);
}

/** 본문이 붙어 사용자가 볼 수 있는 노드. */
export function drawable(node: FlowNode): boolean {
  return node.kind === 'SCREEN' || node.kind === 'STATE';
}

/** 상태는 주인 화면을, 화면은 자신을 돌려준다. */
export function screenOf(flow: Flow, node: FlowNode): FlowNode | undefined {
  return node.kind === 'STATE' ? nodeOf(flow, node.screen) : node;
}

export function frameOf(flow: Flow, node: FlowNode): Frame {
  return node.frame ?? screenOf(flow, node)?.frame ?? flow.frame;
}

/** 상태를 보는 동안에는 주인 화면의 이동도 쓸 수 있다. */
export function usableTransitions(flow: Flow, node: FlowNode): readonly Transition[] {
  const owner = screenOf(flow, node);
  return owner === undefined || owner === node ? node.go : [...node.go, ...owner.go];
}

export function childrenOf(element: FlowElement): readonly FlowElement[] {
  return element.type === 'part' ? Object.values(element.slots).flat() : [];
}

/** 숨긴 요소까지 바깥에서 안쪽 순서로 펼친다. 본문은 서버가 64겹까지만 받지만 재귀 대신 쌓아 두고 돈다. */
export function allElements(body: Body): readonly FlowElement[] {
  const found: FlowElement[] = [];
  const waiting: FlowElement[] = [...body.elements].reverse();
  for (let element = waiting.pop(); element !== undefined; element = waiting.pop()) {
    found.push(element);
    waiting.push(...childrenOf(element).toReversed());
  }
  return found;
}

/** 부모까지 숨기지 않아 실제로 그려지는 요소. */
export function shownElements(body: Body): readonly FlowElement[] {
  const found: FlowElement[] = [];
  const waiting: FlowElement[] = [...body.elements].reverse();
  for (let element = waiting.pop(); element !== undefined; element = waiting.pop()) {
    if (element.hidden) continue;
    found.push(element);
    waiting.push(...childrenOf(element).toReversed());
  }
  return found;
}

export function incoming(
  flow: Flow,
  id: string,
): readonly { readonly from: FlowNode; readonly transition: Transition }[] {
  return flow.nodes.flatMap((from) =>
    from.go.filter((transition) => transition.to === id).map((transition) => ({ from, transition })),
  );
}

/** 처음 열었을 때 보여 줄 노드. 시작에서 가장 가까운 화면이고, 화면이 없으면 시작이다. */
export function firstNode(flow: Flow): FlowNode | undefined {
  const start = flow.nodes.find((node) => node.kind === 'START');
  const seen = new Set<string>();
  const waiting = start === undefined ? [] : [start];
  for (let node = waiting.shift(); node !== undefined; node = waiting.shift()) {
    if (node.kind === 'SCREEN') return node;
    if (seen.has(node.id)) continue;
    seen.add(node.id);
    waiting.push(...node.go.map((next) => nodeOf(flow, next.to)).filter((next) => next !== undefined));
  }
  return flow.nodes.find((node) => node.kind === 'SCREEN') ?? start ?? flow.nodes[0];
}
