import { useLayoutEffect, useRef, useState } from 'react';
import type { Direction, Filter, Reach } from '../../../../domain/flow/filter';
import { everything, firstNear } from '../../../../domain/flow/filter';
import type { Flow } from '../../../../domain/flow/flow';
import type { Picture } from '../../../../domain/flow/picture';
import { Icon } from '../common/Icon';
import { RouteFinder } from './RouteFinder';

const directions: readonly (readonly [Direction, string])[] = [
  ['out', '나가는 쪽'],
  ['in', '들어오는 쪽'],
  ['both', '둘 다'],
];
const reaches: readonly (readonly [Reach, string])[] = [
  [1, '1단계'],
  [2, '2단계'],
  [3, '3단계'],
  ['all', '끝까지'],
];

/** 그래프에서 무엇을 볼지 고르는 줄. 흐름은 바꾸지 않고 보이는 것만 거른다. */
export function GraphFilter({
  flow,
  picture,
  filter,
  selected,
  onFilter,
  onFind,
}: {
  readonly flow: Flow;
  readonly picture: Picture;
  readonly filter: Filter;
  readonly selected: string;
  readonly onFilter: (filter: Filter) => void;
  readonly onFind: (node: string) => void;
}) {
  const [asking, setAsking] = useState(filter.route !== undefined);
  const finding = asking || filter.route !== undefined;
  const { near } = filter;
  const onRoute = picture.route !== undefined;
  const screens = picture.cards.filter((card) => card.states > 0);

  // 모두 보기처럼 누르면 사라지는 버튼이 있다. 키보드로 눌렀으면 초점을 이 줄에 남긴다.
  const bar = useRef<HTMLDivElement>(null);
  const pressed = useRef(false);
  useLayoutEffect(() => {
    if (pressed.current && document.activeElement === document.body)
      bar.current?.querySelector('button')?.focus();
    pressed.current = false;
  }, [filter]);

  return (
    <div
      ref={bar}
      className="graph-choices"
      // onClick을 쓰면 화면 낭독기가 이 줄 전체를 누를 수 있는 것으로 읽는다.
      onClickCapture={() => {
        pressed.current = true;
      }}
    >
      <div className="graph-filter" role="group" aria-label="그래프에서 볼 것">
        {/* 길을 보는 동안에는 길만 남으므로 상태와 주변을 고르는 것이 아무 일도 하지 않는다. */}
        {!onRoute && (
          <>
            {screens.some((card) => !card.expanded) && (
              <button type="button" onClick={() => onFilter({ ...filter, expanded: 'all' })}>
                <Icon name="open" size={14} />
                상태 모두 펼치기
              </button>
            )}
            {screens.some((card) => card.expanded) && (
              <button type="button" onClick={() => onFilter({ ...filter, expanded: [] })}>
                <Icon name="fold" size={14} />
                상태 모두 접기
              </button>
            )}
            <button
              type="button"
              aria-pressed={near !== undefined}
              onClick={() => onFilter({ ...filter, near: near === undefined ? firstNear : undefined })}
            >
              <Icon name="near" size={14} />
              고른 화면 주변만
            </button>
            {near !== undefined && (
              <span className="graph-near">
                <select
                  aria-label="주변의 방향"
                  value={near.direction}
                  onChange={(event) =>
                    onFilter({ ...filter, near: { ...near, direction: event.target.value as Direction } })
                  }
                >
                  {directions.map(([value, name]) => (
                    <option key={value} value={value}>
                      {name}
                    </option>
                  ))}
                </select>
                <select
                  aria-label="주변의 단계"
                  value={near.reach}
                  onChange={(event) => {
                    const reach = reaches.find(([value]) => String(value) === event.target.value)?.[0];
                    onFilter({ ...filter, near: { ...near, reach: reach ?? near.reach } });
                  }}
                >
                  {reaches.map(([value, name]) => (
                    <option key={value} value={value}>
                      {name}
                    </option>
                  ))}
                </select>
              </span>
            )}
          </>
        )}
        <button
          type="button"
          aria-pressed={filter.onlyPressed}
          onClick={() => onFilter({ ...filter, onlyPressed: !filter.onlyPressed })}
        >
          <Icon name="user" size={14} />
          사람이 누르는 이동만
        </button>
        <button
          type="button"
          aria-pressed={finding}
          onClick={() => {
            setAsking(!finding);
            if (filter.route !== undefined) onFilter({ ...filter, route: undefined });
          }}
        >
          <Icon name="route" size={14} />길 찾기
        </button>
        <Seen
          picture={picture}
          onShowAll={() => {
            setAsking(false);
            onFilter(everything);
          }}
        />
      </div>
      {finding && (
        <RouteFinder
          flow={flow}
          route={picture.route}
          filter={filter}
          selected={selected}
          onFilter={onFilter}
          onFind={onFind}
        />
      )}
    </div>
  );
}

/** 숨긴 것이 있으면 늘 알린다. 전체를 보는 줄 알고 빠진 것을 놓치지 않게 한다. */
function Seen({ picture, onShowAll }: { readonly picture: Picture; readonly onShowAll: () => void }) {
  const { cards, total } = picture;
  const moves = cards.reduce((sum, card) => sum + card.hidden.length, 0);
  const all = cards.length === total;
  return (
    <span className="graph-seen">
      <span role="status">
        {(!all || moves > 0) && `${total}개 가운데 ${cards.length}개 보는 중`}
        {all && moves > 0 && ` · 이동 ${moves}개 가림`}
      </span>
      {(!all || moves > 0) && (
        <button type="button" className="link" onClick={onShowAll}>
          모두 보기
        </button>
      )}
    </span>
  );
}
