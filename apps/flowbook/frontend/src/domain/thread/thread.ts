export type ThreadStatus = 'OPEN' | 'ANSWERED' | 'RESOLVED';
export type AnchorTarget = 'SAME' | 'CHANGED' | 'DELETED';

export interface Anchor {
  readonly version: number;
  readonly node?: string;
  readonly el?: string;
}

export interface Comment {
  readonly id: string;
  readonly by: { readonly login: string; readonly client?: string };
  readonly at: string;
  readonly editedAt?: string;
  readonly body: string;
}

export interface Thread {
  readonly id: string;
  readonly status: ThreadStatus;
  readonly anchor: Anchor;
  readonly target: AnchorTarget;
  readonly comments: readonly Comment[];
}

export interface NewThread {
  readonly version: number;
  readonly node?: string;
  readonly el?: string;
  readonly body: string;
}

/** 에이전트는 사람과 같은 계정으로 쓴다. 에이전트가 쓴 댓글은 사람이 고칠 수 없다. */
export function writtenBy(comment: Comment, login: string | undefined): boolean {
  return comment.by.client === undefined && comment.by.login === login;
}

/** 답을 준 스레드로 바꾼다. 마지막 댓글을 지우면 스레드도 없어진다. */
export function withThread(threads: readonly Thread[], changed: Thread): readonly Thread[] {
  if (changed.comments.length === 0) return threads.filter((thread) => thread.id !== changed.id);
  return threads.some((thread) => thread.id === changed.id)
    ? threads.map((thread) => (thread.id === changed.id ? changed : thread))
    : [...threads, changed];
}

const urgency: Readonly<Record<ThreadStatus, number>> = { ANSWERED: 0, OPEN: 1, RESOLVED: 2 };

/** 사람이 확인할 차례인 답변함을 먼저, 해결한 것을 마지막에 둔다. */
export function byUrgency(threads: readonly Thread[]): readonly Thread[] {
  return threads.toSorted(
    (a, b) =>
      urgency[a.status] - urgency[b.status] ||
      (b.comments.at(-1)?.at ?? '').localeCompare(a.comments.at(-1)?.at ?? ''),
  );
}
