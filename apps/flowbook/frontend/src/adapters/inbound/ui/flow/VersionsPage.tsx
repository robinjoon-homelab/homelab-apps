import { Link, useParams } from 'react-router';
import { UNCHANGED } from '../../../../application/backend';
import { useBackend } from '../common/BackendContext';
import { Empty, Ready, usePageTitle, When, Who } from '../common/parts';
import { useResource } from '../common/useResource';

export function VersionsPage() {
  const { id = '' } = useParams();
  const backend = useBackend();
  const resource = useResource(`versions ${id}`, async () => {
    const [flow, versions] = await Promise.all([backend.flow(id), backend.versions(id)]);
    return flow === UNCHANGED ? UNCHANGED : { value: { flow: flow.value, versions } };
  });
  usePageTitle('버전 이력');
  const address = `/flows/${encodeURIComponent(id)}`;
  return (
    <div className="page">
      <Ready resource={resource} what="버전 이력">
        {({ flow, versions }) => (
          <>
            <nav aria-label="현재 위치" className="crumbs">
              <Link to="/">스페이스</Link>
              <Link to={`/spaces/${encodeURIComponent(flow.space.slug)}`}>{flow.space.name}</Link>
              <Link to={address}>{flow.title}</Link>
            </nav>
            <h1>버전 이력</h1>
            <p className="lead">예전 버전은 보기만 할 수 있습니다. 되돌리려면 에이전트에게 맡기세요.</p>
            {versions.length === 0 ? (
              <Empty title="아직 버전이 없습니다" />
            ) : (
              <ol className="rows">
                {versions.map((version) => (
                  <li key={version.version}>
                    <div className="row-main">
                      <Link
                        to={
                          version.version === flow.latest ? address : `${address}?version=${version.version}`
                        }
                      >
                        버전 {version.version}
                      </Link>
                      <small className="quiet">
                        {version.summary === '' ? '설명 없음' : version.summary}
                      </small>
                    </div>
                    {version.version === flow.latest && (
                      <span className="badge" data-tone="ok">
                        지금 버전
                      </span>
                    )}
                    <span className="row-changed quiet">
                      <When at={version.at} /> <Who by={version.by} />
                    </span>
                  </li>
                ))}
              </ol>
            )}
          </>
        )}
      </Ready>
    </div>
  );
}
