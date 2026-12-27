import { useLayoutEffect, useMemo, useRef, useState } from 'react';
import type { Filter } from '../../../../domain/flow/filter';
import { withStates } from '../../../../domain/flow/filter';
import type { Flow } from '../../../../domain/flow/flow';
import type { PlacedCard } from '../../../../domain/flow/layout';
import { layOut } from '../../../../domain/flow/layout';
import type { Card, Picture } from '../../../../domain/flow/picture';
import { pictureOf } from '../../../../domain/flow/picture';
import type { NotedFinding } from '../../../../domain/flow/review';
import { kindName } from '../../../../domain/flow/words';
import { Icon } from '../common/Icon';
import { GraphDetail } from './GraphDetail';
import type { Came } from './GraphEdges';
import { edgeKey, GraphEdges, GraphLegend } from './GraphEdges';
import { GraphFilter } from './GraphFilter';
import type { Detail } from './GraphNode';
import { GraphNode } from './GraphNode';
import { NodePicker } from './NodePicker';
import { refocus, useGraphViewport } from './useGraphViewport';
import { nameScale, readableScale } from './viewport';

export interface GraphViewProps {
  readonly flow: Flow;
  readonly findings: readonly NotedFinding[];
  readonly selected: string;
  readonly came: Came | undefined;
  readonly comments: ReadonlyMap<string, number>;
  readonly filter: Filter;
  readonly onFilter: (filter: Filter) => void;
  /** 그래프에서 카드나 이동을 눌렀다. */
  readonly onOpen: (node: string) => void;
  /** 이름이나 길에서 골랐다. 그래프를 보던 자리에 머문다. */
  readonly onFind: (node: string) => void;
}

export function GraphView(props: GraphViewProps) {
  const { flow, findings, selected, came, comments, filter, onFilter, onOpen, onFind } = props;
  const picture = useMemo(() => pictureOf(flow, filter, selected), [flow, filter, selected]);
  const layout = useMemo(() => layOut(picture), [picture]);
  // 보는 모양이 바뀌면 펼쳐 둔 내용은 다른 그림의 것이 된다. 그때는 닫는다.
  const [asked, setAsked] = useState<{ readonly detail: Detail; readonly on: Picture }>();
  const detail = asked?.on === picture ? asked.detail : undefined;
  const setDetail = (next: Detail) => setAsked({ detail: next, on: picture });
  const [hint, setHint] = useState<{ readonly name: string; readonly x: number; readonly y: number }>();
  const home = picture.cards.find((card) => card.node.id === selected)?.group;
  // 필터를 바꾸거나, 주변만 보면서 다른 화면으로 옮기면 처음처럼 다시 맞춘다.
  const look = JSON.stringify([filter, filter.near === undefined ? undefined : home]);
  const showEdge = (edge: string) => {
    const [card = '', to = ''] = edge.split(' ');
    setDetail({ card, what: 'moves', to });
  };
  const { pane, view, moving, fit, zoom, hold, focused, size, handlers } = useGraphViewport(
    layout,
    selected,
    look,
    showEdge,
  );
  const cardSize = view.scale >= readableScale ? 'full' : view.scale >= nameScale ? 'name' : 'shape';

  // 누른 버튼이 든 카드가 걸러져 사라지면 초점이 갈 곳을 잃는다. 새로 고른 카드로 옮긴다.
  const opened = useRef(false);
  useLayoutEffect(() => {
    if (opened.current) refocus(pane.current, selected);
    opened.current = false;
  }, [layout, selected, pane]);
  const open = (node: string) => {
    opened.current = true;
    onOpen(node);
  };

  const findingsOf = useMemo(() => {
    const byNode = new Map<string, NotedFinding[]>();
    for (const finding of findings) {
      const node = finding.at[0] ?? '';
      byNode.set(node, [...(byNode.get(node) ?? []), finding]);
    }
    return (card: Card) => [card.node, ...card.folded].flatMap((node) => byNode.get(node.id) ?? []);
  }, [findings]);
  const commentsOf = (card: Card) =>
    [card.node, ...card.folded].reduce((sum, node) => sum + (comments.get(node.id) ?? 0), 0);

  /** 이동을 적지 않은 모양에서는 가리키거나 초점이 가면 칸 밖으로 나가지 않는 자리에 읽을 크기로 보인다. */
  const hinted = ({ card: { node }, x, y, height }: PlacedCard) =>
    setHint({
      name: `${kindName(node)}: ${node.name}`,
      x: Math.max(8, Math.min(size().width - 268, view.x + x * view.scale)),
      y: Math.max(8, Math.min(size().height - 60, view.y + (y + height) * view.scale + 6)),
    });

  return (
    <section className="graph" aria-label="흐름 그래프">
      <div className="graph-tools">
        <NodePicker
          flow={flow}
          label="이름으로 찾기"
          icon="search"
          value={undefined}
          onPick={(node) => onFind(node.id)}
        />
        <span className="tool-group" role="group" aria-label="그래프 크기">
          <button
            type="button"
            className="plain square"
            aria-label="축소"
            title="축소 (-)"
            onClick={() => zoom(0.8)}
          >
            <Icon name="minus" />
          </button>
          <output aria-label="배율">{Math.round(view.scale * 100)}%</output>
          <button
            type="button"
            className="plain square"
            aria-label="확대"
            title="확대 (+)"
            onClick={() => zoom(1.25)}
          >
            <Icon name="plus" />
          </button>
          <button type="button" className="plain" title="전체 맞춤 (0)" onClick={fit}>
            <Icon name="fit" />
            전체
          </button>
        </span>
      </div>
      <GraphFilter
        flow={flow}
        picture={picture}
        filter={filter}
        selected={selected}
        onFilter={onFilter}
        onFind={onFind}
      />
      <div
        ref={pane}
        className="graph-pane"
        data-moving={moving ? '' : undefined}
        role="group"
        aria-label="그래프. 방향키로 옮기고 더하기와 빼기로 크기를 바꿉니다."
        tabIndex={0}
        {...handlers}
      >
        <div
          className="graph-content"
          data-size={cardSize}
          style={{
            width: layout.width,
            height: layout.height,
            transform: `translate(${view.x}px, ${view.y}px) scale(${view.scale})`,
          }}
        >
          {layout.groups.map((group) => (
            <div
              key={group.screen}
              className="graph-group"
              style={{ left: group.x, top: group.y, width: group.width, height: group.height }}
            />
          ))}
          <GraphEdges
            layout={layout}
            selected={selected}
            came={came}
            route={picture.route !== undefined}
            shown={detail?.what === 'moves' ? edgeKey(detail.card, detail.to ?? '') : undefined}
          />
          {layout.cards.map((placed) => {
            const { card } = placed;
            const { id } = card.node;
            return (
              <GraphNode
                key={id}
                placed={placed}
                flow={flow}
                size={cardSize}
                scale={view.scale}
                selected={id === selected}
                findings={findingsOf(card)}
                comments={commentsOf(card)}
                onOpen={open}
                onDetail={(what, to) => setDetail({ card: id, what, to })}
                onStates={() => {
                  hold(id);
                  onFilter(withStates(flow, filter, id, !card.expanded));
                }}
                onFocus={() => focused(id)}
                onHint={(shown) => (shown ? hinted(placed) : setHint(undefined))}
              />
            );
          })}
        </div>
        {cardSize !== 'full' && hint !== undefined && (
          <span className="graph-hint" style={{ left: hint.x, top: hint.y }}>
            {hint.name}
          </span>
        )}
        {layout.cards.length === 0 && <p className="message quiet">아직 그래프에 노드가 없습니다.</p>}
      </div>
      {detail !== undefined && (
        <GraphDetail
          flow={flow}
          detail={detail}
          card={picture.cards.find((card) => card.node.id === detail.card)}
          findingsOf={findingsOf}
          onOpen={open}
          onClose={() => setAsked(undefined)}
        />
      )}
      <GraphLegend />
    </section>
  );
}
