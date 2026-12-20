import { useState } from 'react';
import type { AgentAccount, Permissions } from '../../../../../domain/connection/connection';
import { useServices } from '../../../../../config/ServicesContext';
import { Dialog } from '../../common/Dialog';
import { ErrorBox, errorMessage } from '../../common/States';
import { useLoad } from '../../hooks/useLoad';

import { GrantFields } from './ConnectionGrantFields';

export function RegrantDialog({
  connection,
  onClose,
  onSaved,
}: {
  connection: AgentAccount;
  onClose: () => void;
  onSaved: () => void;
}) {
  const services = useServices();
  const spaces = useLoad('regrant-spaces', () => services.spaces.list());
  const [grant, setGrant] = useState<Permissions>({
    spaces: connection.spaces,
    manageGlobalLibrary: connection.manageGlobalLibrary,
  });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const save = async (): Promise<void> => {
    setBusy(true);
    setError(null);
    try {
      await services.connections.update(connection.id, grant);
      onSaved();
    } catch (failure) {
      setError(failure);
      setBusy(false);
    }
  };

  return (
    <Dialog
      open
      title="계정 권한 변경"
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn" onClick={onClose}>
            취소
          </button>
          <button
            type="button"
            className="btn btn-primary"
            disabled={busy || spaces.state !== 'ready'}
            onClick={() => void save()}
          >
            저장
          </button>
        </>
      }
    >
      <p className="small muted">‘{connection.name}’ 계정의 모든 세션에 다음 요청부터 적용됩니다.</p>
      {spaces.state === 'ready' ? (
        <GrantFields value={grant} onChange={setGrant} spaces={spaces.data} />
      ) : null}
      {spaces.state === 'error' ? <ErrorBox error={spaces.error} onRetry={spaces.reload} /> : null}
      {error === null ? null : <p className="field-error">{errorMessage(error)}</p>}
    </Dialog>
  );
}
