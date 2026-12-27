import { useMemo, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router';
import type { Finding, Flow } from '../../../../domain/flow/flow';
import { nodeOf, shownElements } from '../../../../domain/flow/flow';
import { elementOf } from '../../../../domain/flow/describe';
import type { Kit } from '../../../../domain/kit/kit';
import type { Thread } from '../../../../domain/thread/thread';
import { useBackend } from '../common/BackendContext';
import { Icon } from '../common/Icon';
import { Ready, StageBadge, useMediaQuery, usePageTitle } from '../common/parts';
import type { Resource } from '../common/useResource';
import { useResource } from '../common/useResource';
import type { Mark } from '../look/BodySurface';
import { preparedKit } from '../look/preparedKit';
import { AboutPanel } from './AboutPanel';
import { GraphView } from './GraphView';
import { ScreenView } from './ScreenView';
import { ThreadPanel } from './ThreadPanel';
import { useFlowPlace } from './useFlowPlace';

const noKit: Kit = { version: 'draft', releases: [], tokens: [], parts: [] };

export function FlowPage() {
  const { id = '' } = useParams();
  const [params] = useSearchParams();
  const backend = useBackend();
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
        {(value) => <FlowWork key={`${value.id} ${version ?? 'latest'}`} flow={value} threads={threads} />}
      </Ready>
    </div>
  );
}

type Tab = 'screen' | 'threads' | 'about' | 'graph';
type View = 'both' | 'graph' | 'screen';

const tabs: readonly (readonly [Tab, string])[] = [
  ['screen', '화면'],
  ['threads', '댓글'],
  ['about', '설명'],
  ['graph', '그래프'],
];
const views: readonly (readonly [View, string])[] = [
  ['both', '함께'],
  ['graph', '그래프'],
  ['screen', '화면'],
];

function FlowWork({ flow, threads }: { readonly flow: Flow; readonly threads: Resource<readonly Thread[]> }) {
  const backend = useBackend();
  const at = useFlowPlace(flow);
  const narrow = useMediaQuery('(max-width: 899px)');
  const roomy = useMediaQuery('(min-width: 1280px)');
  const [tab, setTab] = useState<Tab>('screen');
  const [chosenView, setView] = useState<View>();
  const [panel, setPanel] = useState<'about' | 'threads'>('about');
  const [picking, setPicking] = useState(false);
  const [showExceptions, setShowExceptions] = useState(false);
  const { slug } = flow.space;
  const kit = useResource(`kit ${slug} ${flow.release ?? 'none'}`, async () => ({
    value: flow.release === undefined ? noKit : await backend.kit(slug, flow.release),
  }));
  const node = nodeOf(flow, at.place.at);
  const findings = useMemo<readonly Finding[]>(
    () => [...flow.gaps, ...flow.violations, ...flow.remaining, ...flow.warnings],
    [flow],
  );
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

  const lostElement =
    at.missing === undefined &&
    at.el !== undefined &&
    elementOf(flow.bodies.get(node?.id ?? ''), at.el) === undefined
      ? at.el
      : undefined;

  const showPanel = (next: 'about' | 'threads') => {
    setPanel(next);
    setTab(next);
  };
  const view = chosenView ?? (roomy ? 'both' : 'screen');
  const shows = (part: 'graph' | 'screen') => (narrow ? tab === part : view === 'both' || view === part);
  const shownPanel = narrow ? (tab === 'about' || tab === 'threads' ? tab : undefined) : panel;
  const loadedKit = kit.loaded.state === 'ready' ? kit.loaded.value : undefined;

  return (
    <>
      <FlowHeader flow={flow} />
      <Notices flow={flow} missing={at.missing} lostElement={lostElement} />
      {narrow ? (
        <Choices label="볼 것" options={tabs} value={tab} onChoose={setTab} />
      ) : (
        <Choices label="보기" options={views} value={view} onChoose={setView} />
      )}
      <div className="flow-work" data-view={narrow ? 'one' : view}>
        {shows('graph') && (
          <GraphView
            // 칸의 폭이 크게 바뀌므로 처음 열 때처럼 다시 맞춘다.
            key={view}
            flow={flow}
            findings={findings}
            selected={at.place.at}
            via={at.place.via}
            comments={comments}
            onOpen={(next) => at.open(next)}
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
                onPick={(el) => {
                  at.pick(el);
                  setPicking(false);
                  showPanel('threads');
                }}
              />
            )}
          </Ready>
        )}
        {/* 쓰던 댓글이 사라지지 않게 보이지 않는 동안에도 남겨 둔다. */}
        <aside className="panel" aria-label="설명과 댓글" hidden={shownPanel === undefined}>
          {!narrow && (
            <Choices
              label="오른쪽 칸"
              options={[
                ['about', '설명'],
                ['threads', `댓글 ${unresolved.length}`],
              ]}
              value={panel}
              onChoose={setPanel}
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
              el={at.el}
              threads={threads}
              onOpen={(next, el) => {
                at.open(next, el);
                setTab('screen');
              }}
            />
          </div>
        </aside>
      </div>
    </>
  );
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

function FlowHeader({ flow }: { readonly flow: Flow }) {
  const space = `/spaces/${encodeURIComponent(flow.space.slug)}`;
  return (
    <header className="flow-head">
      <nav aria-label="현재 위치" className="crumbs">
        <Link to="/">스페이스</Link>
        <Link to={space}>{flow.space.name}</Link>
      </nav>
      <h1>{flow.title}</h1>
      <StageBadge stage={flow.stage} />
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
}: {
  readonly flow: Flow;
  readonly missing: string | undefined;
  readonly lostElement: string | undefined;
}) {
  const [seen, setSeen] = useState(flow.version);
  return (
    <>
      {flow.version !== flow.latest && (
        <p className="strip old" role="status">
          <Icon name="history" />
          <strong>예전 버전 {flow.version}입니다. 읽기 전용입니다.</strong>
          <Link to={`/flows/${encodeURIComponent(flow.id)}`}>지금 버전 {flow.latest}(으)로 가기</Link>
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
