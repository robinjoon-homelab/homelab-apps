import { useState } from 'react';
import type { ApiErrorKind } from '../../../../application/apiError';
import { errorKind } from '../../../../application/apiError';
import type { Connection } from '../../../../domain/shared/connection';
import { connectionStatus } from '../../../../domain/shared/connection';
import { useBackend } from '../common/BackendContext';
import { ConfirmDialog } from '../common/ConfirmDialog';
import { Empty, failureText, Ready, usePageTitle, When } from '../common/parts';
import { useSession } from '../common/session';
import { useResource } from '../common/useResource';

const permissions: Readonly<Record<string, string>> = { read: '읽기', comment: '읽기와 댓글', edit: '편집' };
const statusNames = { ACTIVE: '쓰는 중', EXPIRED: '만료됨', REVOKED: '회수함' } as const;

export function ConnectionsPage() {
  const backend = useBackend();
  const { report } = useSession();
  const [revoking, setRevoking] = useState<Connection>();
  const [failure, setFailure] = useState<ApiErrorKind>();
  usePageTitle('연결');
  const resource = useResource('connections', async () => {
    const [connections, spaces] = await Promise.all([backend.connections(), backend.spaces()]);
    return {
      value: { connections, names: new Map(spaces.map((space) => [space.id, space.name])), now: Date.now() },
    };
  });

  const revoke = async (connection: Connection) => {
    setFailure(undefined);
    try {
      await backend.revokeConnection(connection.id);
      resource.reload();
    } catch (error) {
      report(error);
      setFailure(errorKind(error));
    }
  };

  return (
    <div className="page">
      <h1>연결</h1>
      <p className="lead">이 앱에 붙은 에이전트입니다. 회수하면 그 에이전트는 바로 읽지도 쓰지도 못합니다.</p>
      {failure !== undefined && (
        <p className="strip" role="alert">
          회수하지 못했습니다. {failureText(failure)}
        </p>
      )}
      <Ready resource={resource} what="연결">
        {({ connections, names, now }) =>
          connections.length === 0 ? (
            <Empty title="연결한 에이전트가 없습니다">
              <p>MCP 클라이언트에 이 앱의 주소 뒤에 /mcp를 붙여 등록하면 승인 화면이 열립니다.</p>
            </Empty>
          ) : (
            <ul className="rows">
              {connections.map((connection) => (
                <ConnectionRow
                  key={connection.id}
                  connection={connection}
                  names={names}
                  now={now}
                  onRevoke={() => setRevoking(connection)}
                />
              ))}
            </ul>
          )
        }
      </Ready>
      {revoking !== undefined && (
        <ConfirmDialog
          title={`${revoking.clientName} 연결을 회수할까요?`}
          confirm="회수"
          onConfirm={() => void revoke(revoking)}
          onClose={() => setRevoking(undefined)}
        >
          다시 쓰려면 그 클라이언트에서 처음부터 연결하고 승인해야 합니다.
        </ConfirmDialog>
      )}
    </div>
  );
}

function ConnectionRow({
  connection,
  names,
  now,
  onRevoke,
}: {
  readonly connection: Connection;
  readonly names: ReadonlyMap<string, string>;
  readonly now: number;
  readonly onRevoke: () => void;
}) {
  const status = connectionStatus(connection, now);
  const spaces = connection.spaces?.map((id) => names.get(id) ?? '없어진 스페이스').join(', ');
  return (
    <li>
      <div className="row-main">
        <strong>{connection.clientName}</strong>
        {connection.clientHost !== undefined && <small className="quiet">{connection.clientHost}</small>}
      </div>
      <span className="badge" data-tone={status === 'ACTIVE' ? 'ok' : 'plain'}>
        {statusNames[status]}
      </span>
      <span className="row-changed quiet">
        {permissions[connection.permission] ?? connection.permission} · {spaces ?? '모든 스페이스'}
        <br />
        {connection.lastUsedAt === undefined ? '아직 쓰지 않음' : <When at={connection.lastUsedAt} />}
        {connection.lastUsedAt !== undefined && ' 마지막으로 씀'}
        {status === 'ACTIVE' && (
          <>
            {' · '}
            <When at={connection.expiresAt} />에 만료
          </>
        )}
      </span>
      {status === 'ACTIVE' && (
        <button
          type="button"
          className="danger"
          aria-label={`${connection.clientName} 연결 회수`}
          onClick={onRevoke}
        >
          회수
        </button>
      )}
    </li>
  );
}
