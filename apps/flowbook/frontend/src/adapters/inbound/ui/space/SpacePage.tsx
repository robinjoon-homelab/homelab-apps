import { Link, useParams } from 'react-router';
import type { FlowSummary, Space } from '../../../../domain/space/space';
import { useBackend } from '../common/BackendContext';
import { Icon } from '../common/Icon';
import { Empty, Ready, StageBadge, ThreadCounts, usePageTitle, When, Who } from '../common/parts';
import { plain, useResource } from '../common/useResource';

export function SpacePage() {
  const { slug = '' } = useParams();
  const backend = useBackend();
  const space = useResource(
    `space ${slug}`,
    plain(() => backend.space(slug)),
  );
  return (
    <div className="page">
      <Ready resource={space} what="스페이스">
        {(value) => <SpaceContent space={value} />}
      </Ready>
    </div>
  );
}

function SpaceContent({ space }: { readonly space: Space }) {
  usePageTitle(space.name);
  const kit = `/spaces/${encodeURIComponent(space.slug)}/kit`;
  return (
    <>
      <nav aria-label="현재 위치" className="crumbs">
        <Link to="/">스페이스</Link>
      </nav>
      <h1>{space.name}</h1>
      <section className="kit-link">
        <div>
          <h2>디자인 시스템</h2>
          <p className="quiet">
            {space.release === undefined ? '아직 발행한 버전이 없습니다.' : `버전 ${space.release}`}
            {space.draftChanged && ' · 발행하지 않은 변경이 초안에 있습니다.'}
          </p>
        </div>
        <Link className="button" to={space.release === undefined ? `${kit}?version=draft` : kit}>
          토큰과 부품 보기
          <Icon name="forward" />
        </Link>
      </section>
      <h2>흐름</h2>
      {space.flows.length === 0 ? (
        <Empty title="아직 흐름이 없습니다">
          <p>에이전트에게 이 스페이스에 화면 흐름을 만들어 달라고 하세요.</p>
        </Empty>
      ) : (
        <ul className="rows">
          {space.flows.map((flow) => (
            <FlowRow key={flow.id} flow={flow} />
          ))}
        </ul>
      )}
      {space.remotes.length > 0 && <p className="quiet remotes">이어진 저장소: {space.remotes.join(', ')}</p>}
    </>
  );
}

function FlowRow({ flow }: { readonly flow: FlowSummary }) {
  return (
    <li>
      <div className="row-main">
        <Link to={`/flows/${encodeURIComponent(flow.id)}`}>{flow.title}</Link>
        <small className="quiet">{flow.path}</small>
      </div>
      <StageBadge stage={flow.stage} />
      <span className="row-changed quiet">
        버전 {flow.version} · <When at={flow.updatedAt} /> <Who by={flow.updatedBy} />
      </span>
      <ThreadCounts open={flow.openThreads} answered={flow.answeredThreads} />
    </li>
  );
}
