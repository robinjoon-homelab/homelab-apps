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

  const { trail, missing } = useMemo(() => {
    const known = survivingTrail(flow, trailFrom(location.state));
    const node = nodeOf(flow, asked) ?? firstNode(flow);
    const lost = asked !== undefined && nodeOf(flow, asked) === undefined ? asked : undefined;
    if (node === undefined) return { trail: [{ at: '', layers: [] }], missing: lost };
    return { trail: known.at(-1)?.at === node.id ? known : [placeAt(flow, node.id)], missing: lost };
  }, [flow, location.state, asked]);

  const move = useCallback(
    (next: readonly Place[], element?: string, replace = false) => {
      const search = new URLSearchParams(params);
      search.set('node', next.at(-1)?.at ?? '');
      if (element === undefined) search.delete('el');
      else search.set('el', element);
      const state = { trail: next.slice(-TRAIL_LIMIT) };
      void navigate({ search: `?${search.toString()}` }, { state, replace, preventScrollReset: true });
    },
    [params, navigate],
  );

  const place = trail.at(-1) ?? { at: '', layers: [] };
  return {
    place,
    trail,
    el,
    missing,
    go: (transition) => {
      const next = follow(flow, place, transition);
      if (next !== null) move([...trail, next]);
    },
    open: (node, element) => move([...trail, placeAt(flow, node)], element),
    pick: (element) => move(trail, element, true),
    backTo: (index) => move(trail.slice(0, index + 1)),
  };
}

/** 방문 기록은 다른 버전의 화면이 남긴 값일 수 있다. 모양이 다르면 버린다. */
function trailFrom(state: unknown): readonly Place[] {
  const trail = (state as { trail?: unknown } | null)?.trail;
  if (!Array.isArray(trail)) return [];
  return trail.every(
    (place: Partial<Place> | null) => typeof place?.at === 'string' && Array.isArray(place.layers),
  )
    ? (trail as readonly Place[])
    : [];
}
