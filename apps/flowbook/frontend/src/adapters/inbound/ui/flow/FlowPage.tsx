import { useMemo, useState } from 'react';
import { Link, useLocation, useParams, useSearchParams } from 'react-router';
import { elementOf } from '../../../../domain/flow/describe';
import type { Flow, FlowNode } from '../../../../domain/flow/flow';
import { nodeOf, shownElements } from '../../../../domain/flow/flow';
import type { NotedFinding, PointsToReview } from '../../../../domain/flow/review';
import { notedFindings, pointsToReview } from '../../../../domain/flow/review';
import type { Kit } from '../../../../domain/kit/kit';
import type { Thread } from '../../../../domain/thread/thread';
import { useBackend } from '../common/BackendContext';
import { Icon } from '../common/Icon';
import { Ready, StageBadge, useMediaQuery, usePageTitle } from '../common/parts';
import type { Resource } from '../common/useResource';
import { useResource } from '../common/useResource';
import type { DrawReport } from '../look/drawBody';
import type { Mark } from '../look/marks';
import { preparedKit } from '../look/preparedKit';
import { AboutPanel } from './AboutPanel';
import { writeFilter } from './filterAddress';
import { FindingsMenu, ReviewMenu } from './FlowMenus';
import type { Came } from './GraphEdges';
import { GraphView } from './GraphView';
import { ScreenView, STAGE_ID } from './ScreenView';
import { ThreadPanel } from './ThreadPanel';
import { useComposer } from './useComposer';
import type { FlowPlace } from './useFlowPlace';
import { useFlowPlace } from './useFlowPlace';

const noKit: Kit = { version: 'draft', releases: [], tokens: [], parts: [] };

type Tab = 'screen' | 'threads' | 'about' | 'graph';
type View = 'both' | 'graph' | 'screen';
type Panel = 'about' | 'threads';

/** 화면을 어떻게 나눠 보고 있는지. 예전 버전으로 옮겨도 그대로 둔다. */
interface Arrangement {
  /** 좁은 폭에서 보는 것 하나. */
  readonly tab: Tab;
  /** 넓은 폭에서 고른 보기. 고르지 않았으면 폭에 맞춰 정한다. */
  readonly view?: View;
  readonly panel: Panel;
}

/** 댓글을 보러 왔을 때 링크에 싣는 값. */
export const openThreads = { panel: 'threads' } as const;

export function FlowPage() {
  const { id = '' } = useParams();
  const [params] = useSearchParams();
  const location = useLocation();
  const backend = useBackend();
  const [arrangement, setArrangement] = useState<Arrangement>(() =>
    (location.state as Partial<typeof openThreads> | null)?.panel === 'threads'
      ? { tab: 'threads', panel: 'threads' }
      : { tab: 'screen', panel: 'about' },
  );
  const asked = params.get('version');
  const version = asked !== null && /^\d+$/.test(asked) ? Number(asked) : undefined;
  // 예전 버전은 바뀌지 않으므로 다시 묻지 않는다.
  const flow = useResource(
    `flow ${id} ${version ?? 'latest'}`,
    (etag) => backend.flow(id, { version, etag }),
    version === undefined,
  );
  const threads = useResource(`threads ${id}`, (etag) => backend.threads(id, etag), true);
  return (
    <div className="flow-page">
      <Ready resource={flow} what="흐름">
        {(value) => (
          <FlowWork
            key={`${value.id} ${version ?? 'latest'}`}
            flow={value}
            threads={threads}
            arrangement={arrangement}
            onArrange={(change) => setArrangement((current) => ({ ...current, ...change }))}
          />
        )}
      </Ready>
    </div>
  );
}

const views: readonly (readonly [View, string])[] = [
  ['both', '함께'],
  ['graph', '그래프'],
  ['screen', '화면'],
];

function FlowWork({
  flow,
  threads,
  arrangement,
  onArrange,
}: {
  readonly flow: Flow;
  readonly threads: Resource<readonly Thread[]>;
  readonly arrangement: Arrangement;
  readonly onArrange: (change: Partial<Arrangement>) => void;
}) {
  const backend = useBackend();
  const at = useFlowPlace(flow);
  const narrow = useMediaQuery('(max-width: 899px)');
  const roomy = useMediaQuery('(min-width: 1280px)');
  const { tab, panel } = arrangement;
  const [picking, setPicking] = useState(false);
  const [showExceptions, setShowExceptions] = useState(false);
  const [drawn, setDrawn] = useState<{ readonly node: string; readonly report: DrawReport }>();
  const { slug } = flow.space;
  const kit = useResource(`kit ${slug} ${flow.release ?? 'none'}`, async () => ({
    value: flow.release === undefined ? noKit : await backend.kit(slug, flow.release),
  }));
  const loadedKit = kit.loaded.state === 'ready' ? kit.loaded.value : undefined;
  const node = nodeOf(flow, at.place.at);
  const composer = useComposer(flow, node, at.el);
  const findings = useMemo(() => notedFindings(flow), [flow]);
  const points = useMemo(() => pointsToReview(flow, loadedKit), [flow, loadedKit]);
  const unresolved = useMemo(
    () =>
      threads.loaded.state === 'ready'
        ? threads.loaded.value.filter((thread) => thread.status !== 'RESOLVED')
        : [],
    [threads.loaded],
  );
  const marks = useMarks(flow, node?.id, at.el, showExceptions, unresolved);
  const comments = useMemo(() => {
    const counts = new Map<string, number>();
    for (const { anchor } of unresolved) {
      if (anchor.node !== undefined) counts.set(anchor.node, (counts.get(anchor.node) ?? 0) + 1);
    }
    return counts;
  }, [unresolved]);
  usePageTitle(node === undefined ? flow.title : `${node.name} · ${flow.title}`);

  const view = arrangement.view ?? (roomy ? 'both' : 'screen');
  const shows = (part: 'graph' | 'screen') => (narrow ? tab === part : view === 'both' || view === part);
  const shownPanel = narrow ? (tab === 'about' || tab === 'threads' ? tab : undefined) : panel;
  const report = drawn?.node === node?.id ? drawn?.report : undefined;
  /** 그래프에서 노드를 골랐다. 좁은 폭에서만 화면으로 옮긴다. */
  const openNode = (next: string, el?: string) => {
    at.open(next, el);
    onArrange({ tab: 'screen' });
  };
  /** 목록이나 댓글에서 그 자리를 눌렀다. 그래프만 보고 있었으면 화면도 연다. */
  const openPlace = (next: string, el?: string) => {
    openNode(next, el);
    if (view === 'graph') onArrange({ view: roomy ? 'both' : 'screen' });
  };
  const threadsName = `댓글 ${unresolved.length}`;
  const latest = latestAddress(flow, node, at);

  return (
    <>
      <FlowHeader
        flow={flow}
        kit={loadedKit}
        findings={findings}
        points={points}
        onOpen={(next, el) => {
          openPlace(next, el);
          onArrange({ panel: 'about' });
          if (el !== undefined) setShowExceptions(true);
        }}
      />
      <Notices
        flow={flow}
        missing={at.missing}
        lostElement={lost(flow, node, at.el, at.missing)}
        latest={latest}
      />
      {narrow ? (
        <Choices
          label="볼 것"
          options={[
            ['screen', '화면'],
            ['threads', threadsName],
            ['about', '설명'],
            ['graph', '그래프'],
          ]}
          value={tab}
          onChoose={(next) => onArrange({ tab: next })}
        />
      ) : (
        <Choices label="보기" options={views} value={view} onChoose={(next) => onArrange({ view: next })} />
      )}
      <div className="flow-work" data-view={narrow ? 'one' : view}>
        {shows('graph') && shows('screen') && (
          <button
            type="button"
            className="skip-graph"
            onClick={() => document.getElementById(STAGE_ID)?.focus()}
          >
            그래프 건너뛰고 화면으로 가기
          </button>
        )}
        {shows('graph') && (
          <GraphView
            // 칸의 폭이 크게 바뀌므로 처음 열 때처럼 다시 맞춘다.
            key={view}
            flow={flow}
            findings={findings}
            selected={at.place.at}
            came={cameBy(flow, at)}
            comments={comments}
            filter={at.filter}
            onFilter={at.refine}
            onOpen={openNode}
            onFind={at.open}
          />
        )}
        {shows('screen') && (
          <Ready resource={kit} what="디자인 시스템">
            {(value) => (
              <ScreenView
                flow={flow}
                kit={preparedKit(value)}
                at={at}
                picking={picking}
                onPicking={setPicking}
                marks={marks}
                report={report}
                onDrawn={(at, next) => setDrawn({ node: at, report: next })}
                onPick={(el) => {
                  at.pick(el);
                  composer.aim({ node: at.place.at, el });
                  setPicking(false);
                  onArrange({ panel: 'threads', tab: 'threads' });
                }}
              />
            )}
          </Ready>
        )}
        {/* 답글을 쓰던 칸이 닫히지 않게 보이지 않는 동안에도 남겨 둔다. */}
        <aside className="panel" aria-label="설명과 댓글" hidden={shownPanel === undefined}>
          {!narrow && (
            <Choices
              label="오른쪽 칸"
              options={[
                ['about', '설명'],
                ['threads', threadsName],
              ]}
              value={panel}
              onChoose={(next) => onArrange({ panel: next })}
            />
          )}
          <div className="panel-body" hidden={shownPanel !== 'about'}>
            {node !== undefined && (
              <AboutPanel
                flow={flow}
                kit={loadedKit}
                node={node}
                el={at.el}
                findings={findings}
                unseen={report?.unseen}
                showExceptions={showExceptions}
                onShowExceptions={setShowExceptions}
                onOpen={(next) => at.open(next)}
                onPick={at.pick}
              />
            )}
          </div>
          <div className="panel-body" hidden={shownPanel !== 'threads'}>
            <ThreadPanel
              flow={flow}
              kit={loadedKit}
              node={node}
              composer={composer}
              threads={threads}
              latest={latest}
              onOpen={openPlace}
            />
          </div>
        </aside>
      </div>
    </>
  );
}

/** 지금 자리로 오게 한 이동. 그래프에서 바로 골라 왔으면 없다. */
function cameBy(flow: Flow, { place, trail }: FlowPlace): Came | undefined {
  const before = nodeOf(flow, trail.at(-2)?.at);
  if (place.via === undefined || before === undefined) return undefined;
  return { via: place.via, from: [before.id, ...(before.screen === undefined ? [] : [before.screen])] };
}

/** 지금 버전에서 같은 자리를 같은 필터로 여는 주소. */
function latestAddress(flow: Flow, node: FlowNode | undefined, { el, filter }: FlowPlace): string {
  const search = new URLSearchParams();
  if (node !== undefined) search.set('node', node.id);
  if (el !== undefined) search.set('el', el);
  writeFilter(search, filter);
  return `/flows/${encodeURIComponent(flow.id)}?${search.toString()}`;
}

/** 주소가 가리키는데 이 버전의 화면에 없는 요소. */
function lost(
  flow: Flow,
  node: FlowNode | undefined,
  el: string | undefined,
  missingNode: string | undefined,
): string | undefined {
  if (missingNode !== undefined || el === undefined) return undefined;
  return elementOf(flow.bodies.get(node?.id ?? ''), el) === undefined ? el : undefined;
}

function useMarks(
  flow: Flow,
  node: string | undefined,
  el: string | undefined,
  showExceptions: boolean,
  threads: readonly Thread[],
): ReadonlyMap<string, readonly Mark[]> {
  return useMemo(() => {
    const marks = new Map<string, Mark[]>();
    const add = (element: string, mark: Mark) => marks.set(element, [...(marks.get(element) ?? []), mark]);
    const body = flow.bodies.get(node ?? '');
    if (showExceptions && body !== undefined) {
      for (const element of shownElements(body))
        if (element.type === 'exception') add(element.el, 'exception');
    }
    for (const { anchor } of threads) {
      if (anchor.node === node && anchor.el !== undefined) add(anchor.el, 'commented');
    }
    if (el !== undefined) add(el, 'picked');
    return marks;
  }, [flow, node, el, showExceptions, threads]);
}

function Choices<T extends string>({
  label,
  options,
  value,
  onChoose,
}: {
  readonly label: string;
  readonly options: readonly (readonly [T, string])[];
  readonly value: T;
  readonly onChoose: (value: T) => void;
}) {
  return (
    <div className="choices" role="group" aria-label={label}>
      {options.map(([option, name]) => (
        <button key={option} type="button" aria-pressed={option === value} onClick={() => onChoose(option)}>
          {name}
        </button>
      ))}
    </div>
  );
}

function FlowHeader({
  flow,
  kit,
  findings,
  points,
  onOpen,
}: {
  readonly flow: Flow;
  readonly kit: Kit | undefined;
  readonly findings: readonly NotedFinding[];
  readonly points: PointsToReview;
  readonly onOpen: (node: string, el?: string) => void;
}) {
  const space = `/spaces/${encodeURIComponent(flow.space.slug)}`;
  return (
    <header className="flow-head">
      <nav aria-label="현재 위치" className="crumbs">
        <Link to="/">스페이스</Link>
        <Link to={space}>{flow.space.name}</Link>
      </nav>
      <h1>{flow.title}</h1>
      <StageBadge stage={flow.stage} />
      <FindingsMenu flow={flow} findings={findings} onOpen={onOpen} />
      <ReviewMenu flow={flow} kit={kit} points={points} onOpen={onOpen} />
      <span className="flow-links">
        <Link to={`/flows/${encodeURIComponent(flow.id)}/versions`}>
          <Icon name="history" />
          버전 {flow.version}
        </Link>
        {flow.release !== undefined && (
          <Link to={`${space}/kit?version=${flow.release}`}>디자인 시스템 {flow.release}</Link>
        )}
      </span>
    </header>
  );
}

function Notices({
  flow,
  missing,
  lostElement,
  latest,
}: {
  readonly flow: Flow;
  readonly missing: string | undefined;
  readonly lostElement: string | undefined;
  readonly latest: string;
}) {
  const [seen, setSeen] = useState(flow.version);
  return (
    <>
      {flow.version !== flow.latest && (
        <p className="strip old" role="status">
          <Icon name="history" />
          <strong>예전 버전 {flow.version}입니다. 읽기 전용입니다.</strong>
          <Link to={latest}>지금 버전 {flow.latest}(으)로 가기</Link>
        </p>
      )}
      {flow.version !== seen && (
        <p className="strip" role="status">
          보는 사이에 버전 {flow.version}(으)로 바뀌어 새 내용을 보여 줍니다.
          <button type="button" className="link" onClick={() => setSeen(flow.version)}>
            알겠습니다
          </button>
        </p>
      )}
      {missing !== undefined && (
        <p className="strip" role="status">
          주소가 가리키는 노드({missing})가 이 버전에 없어 첫 화면을 보여 줍니다.
        </p>
      )}
      {lostElement !== undefined && (
        <p className="strip" role="status">
          주소가 가리키는 요소({lostElement})가 이 버전의 화면에 없습니다.
        </p>
      )}
    </>
  );
}
