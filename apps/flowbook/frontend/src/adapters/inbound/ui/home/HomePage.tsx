import { Link } from 'react-router';
import { useBackend } from '../common/BackendContext';
import { Empty, Ready, ThreadCounts, usePageTitle } from '../common/parts';
import { plain, useResource } from '../common/useResource';

export function HomePage() {
  const backend = useBackend();
  const spaces = useResource('spaces', plain(backend.spaces));
  usePageTitle('스페이스');
  return (
    <div className="page">
      <h1>스페이스</h1>
      <Ready resource={spaces} what="스페이스">
        {(list) => {
          const answered = list.reduce((sum, space) => sum + space.answeredThreads, 0);
          if (list.length === 0) {
            return (
              <Empty title="아직 스페이스가 없습니다">
                <p>에이전트를 연결하면 에이전트가 스페이스와 흐름을 만듭니다.</p>
              </Empty>
            );
          }
          return (
            <>
              <p className="lead">
                {answered === 0
                  ? '에이전트의 답을 기다리거나 확인할 댓글이 없습니다.'
                  : `에이전트가 답한 댓글 ${answered}개를 아직 해결하지 않았습니다.`}
              </p>
              <ul className="cards">
                {list.map((space) => (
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
            </>
          );
        }}
      </Ready>
    </div>
  );
}
