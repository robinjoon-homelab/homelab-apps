import type { ReactNode } from 'react';
import { useState } from 'react';
import { GrantFields, GrantSummary } from '../settings/ConnectionGrantFields';
import { useSearchParams } from 'react-router';
import { isNotVisible } from '../../../../../application/shared/ports/errors';
import type { AgentAccount, OAuthRequest } from '../../../../../domain/connection/connection';
import {
  EMPTY_GRANT,
  DEFAULT_EXPIRY_DAYS,
  GRANT_ERROR_TEXT,
  requestingClientLabel,
  SCOPE_LABEL,
} from '../../../../../domain/connection/connection';
import type { Space } from '../../../../../domain/space/space';

import { useServices } from '../../../../../config/ServicesContext';
import { ErrorBox, errorMessage, Loading } from '../../common/States';
import { useLoad } from '../../hooks/useLoad';
import { useNow } from '../../hooks/useNow';
import { usePageTitle } from '../../hooks/usePageTitle';
import './oauth.css';

const CLIENT_KIND_TEXT: Record<OAuthRequest['client']['kind'], string> = {
  metadata_document: '클라이언트 메타데이터 문서로 확인한 클라이언트',
  registered: '등록된 클라이언트',
};

function Frame({ children }: { children: ReactNode }) {
  return (
    <div className="approval-screen">
      <div className="approval-card card">{children}</div>
    </div>
  );
}

function Unavailable({ message }: { message: string }) {
  return (
    <Frame>
      <h1 className="approval-title">연결 요청을 처리할 수 없습니다</h1>
      <p className="muted">{message}</p>
      <p className="faint small">에이전트에서 로그인 명령을 다시 실행하면 새 요청이 열립니다.</p>
    </Frame>
  );
}

function ApprovalForm({
  request,
  spaces,
  accounts,
}: {
  accounts: readonly AgentAccount[];
  request: OAuthRequest;
  spaces: readonly Space[];
}) {
  const services = useServices();
  const known = accounts.find((a) => a.clients.includes(request.client.id));
  const [selected, setSelected] = useState('');
  const account = known ?? accounts.find((a) => a.id === selected);
  const [grant, setGrant] = useState(EMPTY_GRANT);
  const [days, setDays] = useState(String(DEFAULT_EXPIRY_DAYS));
  const [errors, setErrors] = useState<readonly string[]>([]);
  const [busy, setBusy] = useState(false);

  const finish = async (action: () => Promise<string | null>): Promise<void> => {
    setBusy(true);
    setErrors([]);
    try {
      const redirectTo = await action();
      // A full navigation hands control back to the MCP client's redirect URI.
      if (redirectTo !== null) window.location.assign(redirectTo);
      else setBusy(false);
    } catch (error) {
      setErrors([errorMessage(error)]);
      setBusy(false);
    }
  };

  const approve = (): Promise<void> =>
    finish(async () => {
      const result = await services.connections.approve(request.id, {
        accountId: account?.id,
        permissions: account ? EMPTY_GRANT : grant,
        expiresInDays: Number(days),
      });
      if (result.ok) return result.value;
      setErrors(result.error.map((error) => GRANT_ERROR_TEXT[error]));
      return null;
    });

  const deny = (): Promise<void> => finish(() => services.connections.deny(request.id));

  return (
    <Frame>
      <p className="approval-eyebrow">에이전트 연결 요청</p>
      <h1 className="approval-host">{requestingClientLabel(request)}</h1>
      <p className="approval-lead">
        <strong>{request.client.name === '' ? requestingClientLabel(request) : request.client.name}</strong>
        이(가) Agent Docs 문서에 접근하려고 합니다.
      </p>
      {request.client.host !== null ? (
        <p className="small muted" style={{ overflowWrap: 'anywhere' }}>
          클라이언트 ID · {request.client.id}
        </p>
      ) : null}
      {request.client.host === null ? (
        <p className="small muted">
          호스트로 확인할 수 없는 직접 등록 클라이언트입니다. 클라이언트 ID: <code>{request.client.id}</code>
        </p>
      ) : null}
      <dl className="approval-facts">
        <dt>클라이언트</dt>
        <dd>{CLIENT_KIND_TEXT[request.client.kind]}</dd>
        <dt>승인 후 돌아갈 곳</dt>
        <dd className="mono">{request.redirectHost}</dd>
        <dt>요청한 권한</dt>
        <dd>{request.requestedScope === null ? '지정 안 함' : SCOPE_LABEL[request.requestedScope]}</dd>
      </dl>
      {request.client.host !== null &&
      request.redirectHost !== request.client.host &&
      request.redirectHost !== 'localhost' &&
      request.redirectHost !== '127.0.0.1' ? (
        <div className="warning-box approval-warning">
          돌아갈 주소({request.redirectHost})가 클라이언트 호스트({request.client.host})와 다릅니다. 직접
          시작한 요청인지 확인하세요.
        </div>
      ) : null}

      <form
        onSubmit={(event) => {
          event.preventDefault();
          void approve();
        }}
      >
        <p className="small">
          직접 시작한 요청인지 확인하세요. 문서 내용이 모델 제공자에게 전달될 수 있습니다.
        </p>
        {!known && request.client.kind === 'registered' ? (
          <label className="field">
            에이전트 계정
            <select className="input" value={selected} onChange={(e) => setSelected(e.target.value)}>
              <option value="">새 계정 만들기</option>
              {accounts
                .filter((a) => !a.clients.some((c) => c.startsWith('script:')))
                .map((a) => (
                  <option value={a.id} key={a.id}>
                    {a.name} · {a.clients.join(', ')}
                  </option>
                ))}
            </select>
            이름만으로 신원을 확인할 수 없습니다. 같은 에이전트일 때만 기존 계정을 선택하세요.
          </label>
        ) : null}
        {account ? (
          <>
            <strong>{account.name} · 모든 세션이 아래 권한을 공유합니다.</strong>
            <GrantSummary account={account} spaces={spaces} />
          </>
        ) : (
          <GrantFields spaces={spaces} value={grant} onChange={setGrant} />
        )}
        <div className="field">
          <label htmlFor="approval-days">만료 (일)</label>
          <input
            id="approval-days"
            className="input"
            type="number"
            min={1}
            max={365}
            value={days}
            onChange={(event) => setDays(event.target.value)}
            style={{ maxWidth: 140 }}
          />
        </div>
        {errors.map((error) => (
          <p key={error} className="field-error">
            {error}
          </p>
        ))}
        <div className="approval-actions">
          <button type="button" className="btn" disabled={busy} onClick={() => void deny()}>
            거절
          </button>
          <button type="submit" className="btn btn-primary" disabled={busy}>
            승인
          </button>
        </div>
      </form>
    </Frame>
  );
}

export function ConnectionApprovalPage() {
  const services = useServices();
  const [params] = useSearchParams();
  const requestId = params.get('request') ?? '';
  const now = useNow();
  const request = useLoad(`oauth-request:${requestId}`, () =>
    requestId === '' ? Promise.resolve(null) : services.connections.getRequest(requestId),
  );
  const accounts = useLoad('approval-accounts', () => services.connections.accounts());
  const spaces = useLoad('approval-spaces', () => services.spaces.list());
  usePageTitle('에이전트 연결 승인');

  if (requestId === '') return <Unavailable message="주소에 연결 요청이 없습니다." />;
  if (request.state === 'error') {
    if (isNotVisible(request.error))
      return <Unavailable message="연결 요청을 찾을 수 없거나 이미 만료되었습니다." />;
    return (
      <Frame>
        <ErrorBox error={request.error} onRetry={request.reload} />
      </Frame>
    );
  }
  if (spaces.state === 'error') {
    return (
      <Frame>
        <ErrorBox error={spaces.error} onRetry={spaces.reload} />
      </Frame>
    );
  }
  if (accounts.state === 'error') return <ErrorBox error={accounts.error} onRetry={accounts.reload} />;
  if (accounts.state === 'loading' || request.state === 'loading' || spaces.state === 'loading')
    return <Loading />;
  if (request.data === null) return <Unavailable message="연결 요청을 찾을 수 없습니다." />;
  if (new Date(request.data.expiresAt).getTime() <= now.getTime()) {
    return <Unavailable message="연결 요청이 만료되었습니다." />;
  }
  return <ApprovalForm accounts={accounts.data} request={request.data} spaces={spaces.data} />;
}
