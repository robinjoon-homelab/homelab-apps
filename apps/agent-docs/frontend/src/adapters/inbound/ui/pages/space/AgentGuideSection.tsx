import { useState } from 'react';
import { Link } from 'react-router';
import type { Space } from '../../../../../domain/space/space';
import { SPACE_GUIDE_ISSUE_TEXT } from '../../../../../domain/space/space';
import { useServices } from '../../../../../config/ServicesContext';
import { ErrorBox, Loading, errorMessage } from '../../common/States';
import { useToast } from '../../common/Toast';
import { useLoad } from '../../hooks/useLoad';

function documentHref(space: Space, documentId: string): string {
  return `/s/${encodeURIComponent(space.slug)}/d/${encodeURIComponent(documentId)}`;
}

/** F5-9: the document agents read before writing here. Only documents of this space outside the trash are offered. */
export function AgentGuideSection({ space, onSaved }: { space: Space; onSaved: (space: Space) => void }) {
  const services = useServices();
  const toast = useToast();
  const documents = useLoad(`space-settings:guide:${space.slug}`, () =>
    services.documents.listInSpace(space.slug),
  );
  const [chosen, setChosen] = useState(space.agentGuide?.documentId ?? '');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const save = async (documentId: string | null): Promise<void> => {
    setBusy(true);
    setError(null);
    try {
      const updated = await services.spaces.setAgentGuide(space, documentId);
      setChosen(updated.agentGuide?.documentId ?? '');
      toast(documentId === null ? '지침 문서 지정을 해제했습니다' : '지침 문서를 지정했습니다');
      onSaved(updated);
    } catch (cause) {
      setError(cause);
    } finally {
      setBusy(false);
    }
  };

  const guide = space.agentGuide ?? null;
  const issue = space.agentGuideIssue ?? null;
  // An ordinary document an agent still reads can be the guide, but the list leaves it out and it opens nowhere here.
  const listed =
    guide === null ||
    documents.state !== 'ready' ||
    documents.data.some((document) => document.id === guide.documentId);
  return (
    <>
      <p className="small muted">
        작성 규칙과 용어를 담은 문서를 지정하면 에이전트가 MCP 연결 안내와 spaces_list·spaces_resolve,
        docs_read 응답에서 이 문서를 먼저 읽으라는 안내를 받습니다.
      </p>
      {guide === null ? null : (
        <p className="small">
          현재 지침:{' '}
          {listed ? <Link to={documentHref(space, guide.documentId)}>{guide.title}</Link> : guide.title}{' '}
          <span className="faint mono">{guide.path}</span>
        </p>
      )}
      {issue === null ? null : <p className="field-error">{SPACE_GUIDE_ISSUE_TEXT[issue]}</p>}
      {documents.state === 'loading' ? <Loading /> : null}
      {documents.state === 'error' ? <ErrorBox error={documents.error} onRetry={documents.reload} /> : null}
      {documents.state === 'ready' ? (
        <div className="guidance-row">
          <select
            className="select"
            aria-label="지침 문서"
            value={chosen}
            onChange={(event) => setChosen(event.target.value)}
          >
            <option value="">지침 문서 없음</option>
            {listed ? null : (
              <option value={guide.documentId}>
                {guide.title} ({guide.path})
              </option>
            )}
            {documents.data.map((document) => (
              <option key={document.id} value={document.id}>
                {document.title === '' ? document.path : `${document.title} (${document.path})`}
              </option>
            ))}
          </select>
          <button
            type="button"
            className="btn btn-small"
            disabled={busy || chosen === '' || chosen === guide?.documentId}
            onClick={() => void save(chosen)}
          >
            지정
          </button>
          <button
            type="button"
            className="btn btn-small"
            disabled={busy || (guide === null && issue === null)}
            onClick={() => void save(null)}
          >
            해제
          </button>
        </div>
      ) : null}
      {error === null ? null : <p className="field-error">{errorMessage(error)}</p>}
    </>
  );
}
