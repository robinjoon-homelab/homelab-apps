import { Link } from 'react-router';
import type { SpaceSummary } from '../../../../domain/space/space';
import type { PlacedThread } from '../../../../domain/thread/thread';
import { useBackend } from '../common/BackendContext';
import { Empty, Ready, ThreadCounts, usePageTitle, When, Who } from '../common/parts';
import { plain, useResource } from '../common/useResource';
import { openThreads } from '../flow/FlowPage';

export function HomePage() {
  const backend = useBackend();
  const spaces = useResource('spaces', plain(backend.spaces));
  usePageTitle('스페이스');
  return (
    <div className="page">
      <h1>스페이스</h1>
      <Ready resource={spaces} what="스페이스">
        {(list) => (list.length === 0 ? <NoSpaces /> : <Spaces spaces={list} />)}
      </Ready>
    </div>
  );
}

function NoSpaces() {
  return (
    <Empty title="아직 스페이스가 없습니다">
      <p>에이전트를 연결하면 에이전트가 스페이스와 흐름을 만듭니다.</p>
    </Empty>
  );
}

function Spaces({ spaces }: { readonly spaces: readonly SpaceSummary[] }) {
  const answered = spaces.reduce((sum, space) => sum + space.answeredThreads, 0);
  return (
    <>
      <ul className="cards">
        {spaces.map((space) => (
          <li key={space.id} className="card">
            <h2>
              <Link to={`/spaces/${encodeURIComponent(space.slug)}`}>{space.name}</Link>
            </h2>
            <p className="quiet">
              흐름 {space.flows}개 ·{' '}
              {space.release === undefined ? '디자인 시스템 없음' : `디자인 시스템 ${space.release}`}
            </p>
            <ThreadCounts open={space.openThreads} answered={space.answeredThreads} />
          </li>
        ))}
      </ul>
      <section aria-labelledby="answered">
        <h2 id="answered">에이전트가 답한 댓글 {answered}개</h2>
        {answered === 0 ? <p className="quiet">해결할 답이 없습니다.</p> : <Answered total={answered} />}
      </section>
    </>
  );
}

/** 답을 읽고 바로 그 자리로 간다. 스페이스 목록과 따로 읽어 한쪽이 실패해도 다른 쪽은 보인다. */
function Answered({ total }: { readonly total: number }) {
  const backend = useBackend();
  const threads = useResource('answered', plain(backend.answeredThreads));
  return (
    <Ready resource={threads} what="답한 댓글">
      {(list) => (
        <>
          {list.length < total && (
            <p className="quiet">최신 {list.length}개만 보입니다. 나머지는 흐름의 댓글에서 볼 수 있습니다.</p>
          )}
          <ul className="answers">
            {list.map((placed) => (
              <Answer key={placed.thread.id} placed={placed} />
            ))}
          </ul>
        </>
      )}
    </Ready>
  );
}

function Answer({ placed: { thread, flow, space } }: { readonly placed: PlacedThread }) {
  const reply = thread.comments.at(-1);
  return (
    <li>
      <Link to={addressOf(flow.id, thread)} state={openThreads}>
        {space.name} › {flow.title}
      </Link>
      <p className="answer-body">{reply?.body}</p>
      <span className="quiet">
        <Who by={reply?.by} /> {reply !== undefined && <When at={reply.at} />}
      </span>
    </li>
  );
}

/** 지워진 자리는 댓글을 단 버전에서 연다. */
function addressOf(flow: string, { anchor, target }: PlacedThread['thread']): string {
  const search = new URLSearchParams();
  if (target === 'DELETED') search.set('version', String(anchor.version));
  if (anchor.node !== undefined) search.set('node', anchor.node);
  if (anchor.el !== undefined) search.set('el', anchor.el);
  const query = search.toString();
  return `/flows/${encodeURIComponent(flow)}${query === '' ? '' : `?${query}`}`;
}
