import { useCallback, useMemo } from 'react';
import { useLocation, useNavigate, useSearchParams } from 'react-router';
import type { Flow, Transition } from '../../../../domain/flow/flow';
import { firstNode, nodeOf } from '../../../../domain/flow/flow';
import type { Place } from '../../../../domain/flow/walk';
import { follow, placeAt, survivingTrail } from '../../../../domain/flow/walk';

const TRAIL_LIMIT = 50;

export interface FlowPlace {
  readonly place: Place;
  /** 지금 자리까지 지나온 길. 마지막이 지금 자리다. */
  readonly trail: readonly Place[];
  /** 고른 요소. */
  readonly el: string | undefined;
  /** 주소의 노드가 이 버전에 없으면 그 ID다. */
  readonly missing: string | undefined;
  readonly go: (transition: Transition) => void;
  readonly open: (node: string, el?: string) => void;
  readonly pick: (el: string | undefined) => void;
  readonly backTo: (index: number) => void;
}

/**
 * 보고 있는 자리를 주소에 둔다. 노드와 요소는 검색 값이라 링크로 전할 수 있고, 지나온 길은 방문 기록에만
 * 남아 브라우저의 뒤로 가기와 함께 움직인다.
 */
export function useFlowPlace(flow: Flow): FlowPlace {
  const [params] = useSearchParams();
  const location = useLocation();
  const navigate = useNavigate();
  const asked = params.get('node') ?? undefined;
  const el = params.get('el') ?? undefined;

  const { steps, missing } = useMemo(() => {
    const known = stepsFrom(location.state).flatMap(({ place, visit }) =>
      survivingTrail(flow, [place]).map((surviving) => ({ place: surviving, visit })),
    );
    const node = nodeOf(flow, asked) ?? firstNode(flow);
    const lost = asked !== undefined && nodeOf(flow, asked) === undefined ? asked : undefined;
    const alone = node === undefined ? { at: '', layers: [] } : placeAt(flow, node.id);
    return {
      steps: node !== undefined && known.at(-1)?.place.at === node.id ? known : [{ place: alone, visit: 0 }],
      missing: lost,
    };
  }, [flow, location.state, asked]);
  const trail = useMemo(() => steps.map((step) => step.place), [steps]);
  const { place, visit } = steps.at(-1) ?? { place: { at: '', layers: [] }, visit: 0 };

  const show = useCallback(
    (next: readonly Step[], element: string | undefined, replace: boolean) => {
      const search = new URLSearchParams(params);
      search.set('node', next.at(-1)?.place.at ?? '');
      if (element === undefined) search.delete('el');
      else search.set('el', element);
      const state = { steps: next.slice(-TRAIL_LIMIT) };
      void navigate({ search: `?${search.toString()}` }, { state, replace, preventScrollReset: true });
    },
    [params, navigate],
  );
  const advance = (next: Place, element?: string) =>
    show([...steps, { place: next, visit: visit + 1 }], element, false);

  return {
    place,
    trail,
    el,
    missing,
    go: (transition) => {
      const next = follow(flow, place, transition);
      if (next !== null) advance(next);
    },
    open: (node, element) => advance(placeAt(flow, node), element),
    pick: (element) => show(steps, element, true),
    // 기록을 새로 쌓으면 브라우저의 뒤로 가기가 방금 떠난 자리로 되돌아간다. 쌓은 만큼 되돌린다.
    backTo: (index) => {
      const to = steps[index]?.visit ?? visit;
      if (to < visit) void navigate(to - visit);
    },
  };
}

/** 지나온 자리와, 그 자리가 방문 기록의 몇 번째인지. 흐름이 바뀌어 자리가 빠져도 되돌릴 칸 수를 안다. */
interface Step {
  readonly place: Place;
  readonly visit: number;
}

/** 방문 기록은 다른 버전의 화면이 남긴 값일 수 있다. 모양이 다르면 버린다. */
function stepsFrom(state: unknown): readonly Step[] {
  const steps = (state as { steps?: unknown } | null)?.steps;
  if (!Array.isArray(steps)) return [];
  const valid = (step: { place?: Partial<Place>; visit?: unknown } | null) =>
    typeof step?.visit === 'number' && typeof step.place?.at === 'string' && Array.isArray(step.place.layers);
  return steps.every(valid) ? (steps as readonly Step[]) : [];
}
