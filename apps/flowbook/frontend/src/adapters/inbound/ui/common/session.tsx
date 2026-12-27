import type { ReactNode } from 'react';
import { createContext, use, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { errorKind } from '../../../../application/apiError';
import { useBackend } from './BackendContext';

interface Session {
  /** 아직 모르면 undefined다. */
  readonly login: string | undefined;
  readonly signedOut: boolean;
  /** 요청이 실패할 때마다 부른다. 로그인이 끝난 것이면 화면 위에 알린다. */
  readonly report: (error: unknown) => void;
  /** 요청이 성공하면 부른다. 다른 탭에서 다시 로그인했으면 알림을 거둔다. */
  readonly recovered: () => void;
  /** 보내지 않은 댓글. 예전 버전을 보러 갔다 와도 이어서 쓸 수 있게 화면 밖에 둔다. */
  readonly draft: (key: string) => string | undefined;
  readonly keepDraft: (key: string, body: string) => void;
}

const SessionContext = createContext<Session | null>(null);

/** 로그인이 끝나도 보던 화면과 쓰던 댓글을 그대로 두고 위에 알리기만 한다. */
export function SessionProvider({ children }: { readonly children: ReactNode }) {
  const backend = useBackend();
  const [login, setLogin] = useState<string>();
  const [signedOut, setSignedOut] = useState(false);
  const report = useCallback((error: unknown) => {
    if (errorKind(error) === 'signedOut') setSignedOut(true);
  }, []);
  const recovered = useCallback(() => setSignedOut(false), []);
  const drafts = useRef(new Map<string, string>());
  const draft = useCallback((key: string) => drafts.current.get(key), []);
  const keepDraft = useCallback((key: string, body: string) => {
    if (body === '') drafts.current.delete(key);
    else drafts.current.set(key, body);
  }, []);

  useEffect(() => {
    backend.me().then((me) => setLogin(me.login), report);
  }, [backend, report]);

  const session = useMemo(
    () => ({ login, signedOut, report, recovered, draft, keepDraft }),
    [login, signedOut, report, recovered, draft, keepDraft],
  );
  return <SessionContext value={session}>{children}</SessionContext>;
}

export function useSession(): Session {
  const session = use(SessionContext);
  if (session === null) throw new Error('SessionProvider 안에서만 쓸 수 있다.');
  return session;
}
