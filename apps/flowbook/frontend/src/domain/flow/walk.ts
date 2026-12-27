import type { Flow, FlowNode, Opening, Transition } from './flow';
import { drawable, nodeOf, screenOf } from './flow';

/** 화면 하나와 그 화면이 열린 방식. 맨 아래만 `PAGE`이고 위는 모두 팝업이나 시트다. */
export interface Layer {
  readonly node: string;
  readonly opening: 'PAGE' | 'SHEET' | 'POPUP';
}

/** 흐름을 따라가다 멈춘 자리. */
export interface Place {
  readonly at: string;
  /** 아래에서 위 순서로 겹친 화면. 판단이나 처리에 있을 때는 그 전에 보던 화면이 남는다. */
  readonly layers: readonly Layer[];
  /** 이 자리에 오게 한 이동. 그래프에서 바로 골라 왔으면 없다. */
  readonly via?: string;
  /** 판단을 거쳐 열릴 화면에 적용할 방식. */
  readonly pending?: 'SHEET' | 'POPUP';
}

const base = (node: string): Layer => ({ node, opening: 'PAGE' });

function isOverlay(opening: Opening): opening is 'SHEET' | 'POPUP' {
  return opening === 'SHEET' || opening === 'POPUP';
}

/** 그래프나 주소로 바로 연 자리. 팝업으로만 열리는 화면이면 그 팝업을 연 화면을 아래에 깐다. */
export function placeAt(flow: Flow, id: string): Place {
  const node = nodeOf(flow, id);
  if (node === undefined || !drawable(node)) return { at: id, layers: [] };
  return { at: id, layers: layersBelow(flow, node, new Set()) };
}

function layersBelow(flow: Flow, node: FlowNode, seen: ReadonlySet<string>): readonly Layer[] {
  const screen = screenOf(flow, node);
  if (screen === undefined || seen.has(screen.id)) return [base(node.id)];
  const opener = openerOf(flow, screen);
  if (opener === undefined) return [base(node.id)];
  const below = layersBelow(flow, opener.from, new Set([...seen, screen.id]));
  return [...below, { node: node.id, opening: opener.opening }];
}

function openerOf(
  flow: Flow,
  screen: FlowNode,
): { readonly from: FlowNode; readonly opening: 'SHEET' | 'POPUP' } | undefined {
  for (const from of flow.nodes.filter(drawable)) {
    const opening = screenOf(flow, from) === screen ? undefined : openingTo(flow, from, screen);
    if (opening !== undefined) return { from, opening };
  }
  return undefined;
}

/** [from]에서 다른 화면을 거치지 않고 [screen]을 팝업이나 시트로 여는 길이 있으면 그 방식. */
function openingTo(flow: Flow, from: FlowNode, screen: FlowNode): 'SHEET' | 'POPUP' | undefined {
  const seen = new Set<string>();
  const waiting = from.go.map((transition) => ({ transition, pending: undefined as Place['pending'] }));
  for (let next = waiting.shift(); next !== undefined; next = waiting.shift()) {
    const { transition, pending } = next;
    const target = nodeOf(flow, transition.to);
    const opening = isOverlay(transition.open) ? transition.open : pending;
    if (target === undefined || transition.open === 'CLOSE') continue;
    if (drawable(target)) {
      if (opening !== undefined && screenOf(flow, target) === screen) return opening;
      continue;
    }
    // 판단은 여는 방식을 이어 가고, 처리와 외부는 새로 정한다. follow와 같은 규칙이다.
    const carried = target.kind === 'DECISION' ? opening : undefined;
    const visit = `${target.id} ${carried ?? ''}`;
    if (seen.has(visit)) continue;
    seen.add(visit);
    waiting.push(...target.go.map((after) => ({ transition: after, pending: carried })));
  }
  return undefined;
}

/** 이동 하나를 따라간다. 도착 노드가 없으면 갈 수 없다. */
export function follow(flow: Flow, place: Place, transition: Transition): Place | null {
  const target = nodeOf(flow, transition.to);
  if (target === undefined) return null;
  const opening = openingOf(flow, place, transition, target);
  if (!drawable(target)) {
    // 판단은 열지 말지 정할 뿐이라 여는 방식을 이어 간다. 처리는 새 화면을 여는 일이 아니다.
    const pending = target.kind === 'DECISION' && isOverlay(opening) ? { pending: opening } : {};
    const layers =
      target.kind === 'END' ? [] : opening === 'CLOSE' ? place.layers.slice(0, -1) : place.layers;
    return { at: target.id, layers, via: transition.id, ...pending };
  }
  return { at: target.id, layers: stacked(flow, place.layers, target, opening), via: transition.id };
}

function openingOf(flow: Flow, place: Place, transition: Transition, target: FlowNode): Opening {
  if (place.pending === undefined || isOverlay(transition.open) || transition.open === 'CLOSE') {
    return transition.open;
  }
  const top = nodeOf(flow, place.layers.at(-1)?.node);
  const returns = top !== undefined && screenOf(flow, top) === screenOf(flow, target);
  return returns ? 'IN_PLACE' : place.pending;
}

function stacked(flow: Flow, layers: readonly Layer[], target: FlowNode, opening: Opening): readonly Layer[] {
  if (isOverlay(opening) && layers.length > 0) return [...layers, { node: target.id, opening }];
  if (opening === 'CLOSE') return backTo(flow, layers.slice(0, -1), target);
  if (opening === 'IN_PLACE') return backTo(flow, layers, target);
  // 새 화면으로 가면 모두 닫힌다. 다만 팝업 안에서 그 팝업의 다른 상태로 옮기면 팝업이 열린 채로 남는다.
  return showing(flow, layers.at(-1), target) ? backTo(flow, layers, target) : [base(target.id)];
}

/**
 * 도착 화면이 겹친 화면 가운데 있으면 그 위를 모두 닫고 그 자리에서 바꾼다. 없으면 모두 닫고 새로 연다.
 * 닫기와 그 자리에서 바뀜이 같은 규칙을 쓴다. 닫기는 맨 위의 화면을 먼저 뺀다.
 */
function backTo(flow: Flow, layers: readonly Layer[], target: FlowNode): readonly Layer[] {
  const index = layers.findLastIndex((layer) => showing(flow, layer, target));
  return index === -1 ? [base(target.id)] : replaced(layers.slice(0, index + 1), index, target);
}

function showing(flow: Flow, layer: Layer | undefined, target: FlowNode): boolean {
  const node = nodeOf(flow, layer?.node);
  const screen = node && screenOf(flow, node);
  return screen !== undefined && screen === screenOf(flow, target);
}

function replaced(layers: readonly Layer[], index: number, target: FlowNode): readonly Layer[] {
  return layers.map((layer, position) => (position === index ? { ...layer, node: target.id } : layer));
}

/** 흐름이 바뀌면 지나온 길에 없어진 노드가 남는다. 남은 노드로만 이어 간다. */
export function survivingTrail(flow: Flow, trail: readonly Place[]): readonly Place[] {
  const exists = (id: string) => nodeOf(flow, id) !== undefined;
  return trail
    .filter((place) => exists(place.at))
    .map((place) =>
      place.layers.every((layer) => exists(layer.node))
        ? place
        : { ...placeAt(flow, place.at), via: place.via },
    );
}
