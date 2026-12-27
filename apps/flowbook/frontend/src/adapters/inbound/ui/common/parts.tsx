import type { ReactNode } from 'react';
import { useEffect, useState } from 'react';
import type { ApiErrorKind } from '../../../../application/apiError';
import type { Stage } from '../../../../domain/flow/flow';
import { stages } from '../../../../domain/flow/words';
import { relativeTime } from '../../../../domain/shared/time';
import type { IconName } from './Icon';
import { Icon } from './Icon';
import { rememberPlace } from './returnPlace';
import type { Resource } from './useResource';

const failures: Readonly<Record<ApiErrorKind, { readonly title: string; readonly body: string }>> = {
  signedOut: {
    title: '로그인이 필요합니다',
    body: '로그인하면 이 화면으로 돌아옵니다.',
  },
  notFound: { title: '찾을 수 없습니다', body: '주소가 바뀌었거나 지워졌거나, 볼 수 있는 권한이 없습니다.' },
  forbidden: {
    title: '요청이 거절됐습니다',
    body: '화면을 연 지 오래됐습니다. 새로 고친 뒤 다시 시도하세요.',
  },
  refused: { title: '요청이 거절됐습니다', body: '서버가 이 요청을 받지 않았습니다.' },
  unavailable: {
    title: '불러오지 못했습니다',
    body: '서버에 연결하지 못했습니다. 연결을 확인하고 다시 시도하세요.',
  },
  unreadable: {
    title: '읽을 수 없는 답입니다',
    body: '화면과 서버의 버전이 다를 수 있습니다. 새로 고친 뒤 다시 시도하세요.',
  },
};

export function failureText(kind: ApiErrorKind): string {
  return failures[kind].body;
}

export function Failure({ kind, onRetry }: { readonly kind: ApiErrorKind; readonly onRetry: () => void }) {
  return (
    <div className="message" role="alert">
      <h2>{failures[kind].title}</h2>
      <p>{failures[kind].body}</p>
      {kind === 'signedOut' ? (
        <a className="button primary" href="/login" onClick={rememberPlace}>
          로그인
        </a>
      ) : kind === 'notFound' ? null : (
        <button type="button" onClick={onRetry}>
          다시 시도
        </button>
      )}
    </div>
  );
}

export function Loading({ what }: { readonly what: string }) {
  return (
    <p className="message quiet" role="status">
      {what} 불러오는 중
    </p>
  );
}

export function Empty({ title, children }: { readonly title: string; readonly children?: ReactNode }) {
  return (
    <div className="message">
      <h2>{title}</h2>
      {children}
    </div>
  );
}

/** 불러오는 중과 실패를 한곳에서 다룬다. 비어 있음은 값을 아는 쪽이 정한다. */
export function Ready<T>({
  resource,
  what,
  children,
}: {
  readonly resource: Resource<T>;
  readonly what: string;
  readonly children: (value: T) => ReactNode;
}) {
  const { loaded, reload } = resource;
  if (loaded.state === 'loading') return <Loading what={what} />;
  if (loaded.state === 'failed') return <Failure kind={loaded.kind} onRetry={reload} />;
  return (
    <>
      {loaded.stale !== undefined && loaded.stale !== 'signedOut' && (
        <p className="strip" role="status">
          {loaded.stale === 'notFound'
            ? '지워졌거나 더는 볼 수 없게 됐습니다.'
            : '새 내용이 있는지 확인하지 못했습니다.'}{' '}
          보이는 것은 마지막으로 받은 {what}입니다.
        </p>
      )}
      {children(loaded.value)}
    </>
  );
}

function useNow(): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, []);
  return now;
}

export function When({ at }: { readonly at: string }) {
  const now = useNow();
  return (
    <time dateTime={at} title={new Date(at).toLocaleString('ko-KR')}>
      {relativeTime(at, now)}
    </time>
  );
}

export function Who({
  by,
}: {
  readonly by: { readonly login: string; readonly client?: string } | undefined;
}) {
  if (by === undefined) return null;
  return by.client === undefined ? (
    <span className="who">{by.login}</span>
  ) : (
    <span className="who agent" title={`${by.login}의 에이전트`}>
      {by.client} <small>에이전트</small>
    </span>
  );
}

const stageIcons: Readonly<Record<Stage, IconName>> = {
  DESIGN: 'decision',
  SCREENS: 'screen',
  COMPLETE: 'check',
};

export function StageBadge({ stage }: { readonly stage: Stage }) {
  return (
    <span className="badge" data-tone={stage === 'COMPLETE' ? 'ok' : stage === 'DESIGN' ? 'warn' : 'plain'}>
      <Icon name={stageIcons[stage]} size={13} />
      {stages[stage]}
    </span>
  );
}

/** 사람이 볼 차례인 답변함을 먼저 보여 준다. */
export function ThreadCounts({ open, answered }: { readonly open: number; readonly answered: number }) {
  if (open === 0 && answered === 0) return <span className="quiet">댓글 없음</span>;
  return (
    <span className="counts">
      {answered > 0 && (
        <span className="badge" data-tone="agent">
          <Icon name="comment" size={13} />
          답변함 {answered}
        </span>
      )}
      {open > 0 && (
        <span className="badge" data-tone="plain">
          <Icon name="comment" size={13} />
          열림 {open}
        </span>
      )}
    </span>
  );
}

export function usePageTitle(title: string): void {
  useEffect(() => {
    document.title = title;
  }, [title]);
}

export function useMediaQuery(query: string): boolean {
  const [matches, setMatches] = useState(() => window.matchMedia(query).matches);
  useEffect(() => {
    const media = window.matchMedia(query);
    const changed = () => setMatches(media.matches);
    changed();
    media.addEventListener('change', changed);
    return () => media.removeEventListener('change', changed);
  }, [query]);
  return matches;
}
