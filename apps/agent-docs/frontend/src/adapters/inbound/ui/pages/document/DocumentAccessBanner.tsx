import { useState } from 'react';
import type { DocumentEditorSession } from '../../../../../application/document/editorSession';
import type { useDocumentAccess } from './useDocumentAccess';
import { errorMessage } from '../../common/States';

type Access = Pick<
  ReturnType<typeof useDocumentAccess>,
  'permission' | 'writable' | 'revoked' | 'resuming' | 'recoveryError' | 'refresh'
>;

function accessReason(access: Access): string {
  if (access.revoked === 'unauthenticated') return '로그인이 필요합니다.';
  if (access.revoked !== null) return '현재 문서에 접근할 수 없습니다.';
  if (access.resuming || access.recoveryError !== null) return '권한을 확인할 때까지 저장을 중단합니다.';
  if (access.permission === 'comment') return '댓글은 남길 수 있지만 본문을 편집할 권한이 없습니다.';
  if (access.permission === 'read') return '읽기 권한만 있습니다.';
  return '현재 읽기 전용입니다.';
}

export function DocumentAccessBanner({
  access,
  session,
}: {
  access: Access;
  session: DocumentEditorSession;
}) {
  if (access.writable) return null;
  return <RetainedDraft access={access} session={session} />;
}

function RetainedDraft({ access, session }: { access: Access; session: DocumentEditorSession }) {
  const [backup, setBackup] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    const text = JSON.stringify(
      { metadata: session.getState().meta, blocks: session.currentBlocks() },
      null,
      2,
    );
    try {
      await navigator.clipboard.writeText(text);
      setBackup(null);
      setCopied(true);
    } catch {
      setCopied(false);
      setBackup(text);
    }
  };
  return (
    <div className="warning-box doc-banner" role="status">
      <div>
        <strong>{accessReason(access)}</strong>
        <p>저장하지 못한 입력은 이 탭에 남아 있습니다. 닫기 전에 문서 정보와 본문을 복사해 두세요.</p>
      </div>
      <button type="button" className="btn" onClick={() => void copy()}>
        입력 복사
      </button>
      {copied && <span>입력을 복사했습니다.</span>}
      {backup !== null && (
        <label className="draft-backup">
          자동 복사에 실패했습니다. 아래 문서 정보와 본문을 선택해 복사하세요.
          <textarea
            className="textarea"
            rows={6}
            readOnly
            value={backup}
            onFocus={(event) => event.currentTarget.select()}
          />
        </label>
      )}
      {access.recoveryError === null ? null : (
        <p role="alert">
          권한을 다시 확인하지 못했습니다. 본문과 손그림 입력은 보존됩니다.{' '}
          {errorMessage(access.recoveryError)}{' '}
          <button
            type="button"
            className="btn btn-small"
            disabled={access.resuming}
            onClick={() => void access.refresh()}
          >
            권한 다시 확인
          </button>
        </p>
      )}
    </div>
  );
}
