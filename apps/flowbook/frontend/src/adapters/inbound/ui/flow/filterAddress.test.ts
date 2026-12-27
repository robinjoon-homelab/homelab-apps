import { describe, expect, it } from 'vitest';
import type { Filter } from '../../../../domain/flow/filter';
import { everything, firstLook } from '../../../../domain/flow/filter';
import { readFilter, writeFilter } from './filterAddress';

const written = (filter: Filter, before = '') => {
  const search = new URLSearchParams(before);
  writeFilter(search, filter);
  return search.toString();
};

describe('주소의 필터', () => {
  it('필터가 없는 주소는 처음 모습이고, 처음 모습은 주소에 아무것도 남기지 않는다', () => {
    expect(readFilter(new URLSearchParams('node=list&el=write&version=3'))).toEqual(firstLook);
    expect(written(firstLook, 'node=list&near=out&from=a&to=b')).toBe('node=list');
  });

  it('고른 것을 주소에 적고 그대로 되읽는다', () => {
    const filters: readonly Filter[] = [
      everything,
      { expanded: ['list', 'form'], onlyPressed: true },
      { ...firstLook, near: { direction: 'both', reach: 'all' }, route: { from: 'a', to: 'b' } },
      { ...firstLook, near: { direction: 'out', reach: 1 } },
      { ...firstLook, near: { direction: 'in', reach: 3 } },
    ];
    for (const filter of filters) {
      expect(readFilter(new URLSearchParams(written(filter)))).toEqual(filter);
    }
  });

  it('모르는 값은 고르지 않은 것으로 본다', () => {
    expect(readFilter(new URLSearchParams('near=up&reach=9&moves=x&states=some&from=a'))).toEqual(firstLook);
    expect(readFilter(new URLSearchParams('near=in&reach=9')).near).toEqual({ direction: 'in', reach: 1 });
  });
});
