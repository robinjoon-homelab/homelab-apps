import type { Direction, Filter, Near, Reach } from '../../../../domain/flow/filter';
import { firstLook, firstNear } from '../../../../domain/flow/filter';

const names = ['states', 'open', 'near', 'reach', 'moves', 'from', 'to'] as const;
const directions: readonly string[] = ['out', 'in', 'both'] satisfies readonly Direction[];
const reaches: Readonly<Record<string, Reach>> = { 1: 1, 2: 2, 3: 3, all: 'all' };

/** 주소의 검색 값에서 필터를 읽는다. 모르는 값은 고르지 않은 것으로 본다. */
export function readFilter(search: URLSearchParams): Filter {
  const [from, to] = [search.get('from'), search.get('to')];
  return {
    expanded: search.get('states') === 'all' ? 'all' : search.getAll('open'),
    onlyPressed: search.get('moves') === 'pressed',
    near: nearFrom(search),
    route: from === null || to === null ? undefined : { from, to },
  };
}

function nearFrom(search: URLSearchParams): Near | undefined {
  const direction = search.get('near');
  if (direction === null || !directions.includes(direction)) return undefined;
  return {
    direction: direction as Direction,
    reach: reaches[search.get('reach') ?? ''] ?? firstNear.reach,
  };
}

/** 처음 모습과 다른 것만 적는다. 필터를 쓰지 않으면 주소가 길어지지 않는다. */
export function writeFilter(search: URLSearchParams, filter: Filter): void {
  for (const name of names) search.delete(name);
  if (filter.expanded === 'all') search.set('states', 'all');
  else for (const screen of filter.expanded) search.append('open', screen);
  if (filter.near !== undefined) {
    search.set('near', filter.near.direction);
    if (filter.near.reach !== firstNear.reach) search.set('reach', String(filter.near.reach));
  }
  if (filter.onlyPressed !== firstLook.onlyPressed) search.set('moves', 'pressed');
  if (filter.route !== undefined) {
    search.set('from', filter.route.from);
    search.set('to', filter.route.to);
  }
}
