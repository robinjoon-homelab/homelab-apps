import { useCallback, useEffect, useRef, useState } from 'react';
import type { ApiErrorKind } from '../../../../application/apiError';
import { errorKind } from '../../../../application/apiError';
import type { Fetched, Unchanged } from '../../../../application/backend';
import { UNCHANGED } from '../../../../application/backend';
import { useSession } from './session';

export const POLL_INTERVAL = 15_000;

export type Loaded<T> =
  | { readonly state: 'loading' }
  | { readonly state: 'failed'; readonly kind: ApiErrorKind }
  | {
      readonly state: 'ready';
      readonly value: T;
      /** 마지막으로 바뀌었는지 묻는 데 실패했다. 보이는 값은 그 전에 받은 것이다. */
      readonly stale: boolean;
    };

export interface Resource<T> {
  readonly loaded: Loaded<T>;
  readonly reload: () => void;
  /** 바꾸는 요청의 답을 다시 읽지 않고 바로 반영한다. */
  readonly update: (change: (current: T) => T) => void;
}

type Load<T> = (etag?: string) => Promise<Fetched<T> | Unchanged>;

interface Held<T> {
  readonly key: string;
  readonly loaded: Loaded<T>;
}

const loading = { state: 'loading' } as const;

/**
 * 값을 읽는다. [key]가 바뀌면 처음부터 다시 읽으므로 [load]가 쓰는 값은 모두 [key]에 넣는다.
 * [poll]이면 탭이 보이는 동안 바뀌었는지만 물어본다.
 */
export function useResource<T>(key: string, load: Load<T>, poll = false): Resource<T> {
  const { report, recovered } = useSession();
  const [attempt, setAttempt] = useState(0);
  const [held, setHeld] = useState<Held<T> | null>(null);
  const current = useRef({ load, etag: undefined as string | undefined, changes: 0 });
  const request = `${key} ${attempt}`;
  const loaded: Loaded<T> = held?.key === request ? held.loaded : loading;
  const ready = loaded.state === 'ready';

  useEffect(() => {
    current.current.load = load;
  });

  useEffect(() => {
    let active = true;
    const settle = (next: Loaded<T>) => {
      if (active) setHeld({ key: request, loaded: next });
    };
    current.current.etag = undefined;
    current.current.load().then(
      (answer) => {
        if (answer === UNCHANGED || !active) return;
        current.current.etag = answer.etag;
        settle({ state: 'ready', value: answer.value, stale: false });
      },
      (error: unknown) => {
        settle({ state: 'failed', kind: errorKind(error) });
        report(error);
      },
    );
    return () => {
      active = false;
    };
  }, [request, report]);

  useEffect(() => {
    if (!poll || !ready) return;
    let active = true;
    const change = (next: (value: T) => Loaded<T>) =>
      setHeld((previous) =>
        previous?.key === request && previous.loaded.state === 'ready'
          ? { key: request, loaded: next(previous.loaded.value) }
          : previous,
      );
    const check = async () => {
      if (document.visibilityState !== 'visible') return;
      const { changes } = current.current;
      try {
        const answer = await current.current.load(current.current.etag);
        // 묻는 사이에 댓글을 달았으면 이 답에는 그 댓글이 없을 수 있다. 버리고 다음에 다시 묻는다.
        if (!active || current.current.changes !== changes) return;
        recovered();
        if (answer === UNCHANGED) {
          change((value) => ({ state: 'ready', value, stale: false }));
          return;
        }
        current.current.etag = answer.etag;
        change(() => ({ state: 'ready', value: answer.value, stale: false }));
      } catch (error) {
        if (!active) return;
        report(error);
        change((value) => ({ state: 'ready', value, stale: true }));
      }
    };
    const timer = window.setInterval(() => void check(), POLL_INTERVAL);
    const shown = () => void check();
    document.addEventListener('visibilitychange', shown);
    return () => {
      active = false;
      window.clearInterval(timer);
      document.removeEventListener('visibilitychange', shown);
    };
  }, [poll, ready, request, report, recovered]);

  const reload = useCallback(() => setAttempt((value) => value + 1), []);
  const update = useCallback((apply: (value: T) => T) => {
    current.current.changes += 1;
    setHeld((previous) =>
      previous?.loaded.state === 'ready'
        ? { ...previous, loaded: { ...previous.loaded, value: apply(previous.loaded.value) } }
        : previous,
    );
  }, []);

  return { loaded, reload, update };
}

/** 표식을 주지 않는 답을 [useResource]가 읽을 수 있게 감싼다. */
export function plain<T>(load: () => Promise<T>): Load<T> {
  return async () => ({ value: await load() });
}
