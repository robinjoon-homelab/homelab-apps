import type { Flow, FlowVersion } from '../domain/flow/flow';
import type { Kit, KitVersion } from '../domain/kit/kit';
import type { Connection } from '../domain/shared/connection';
import type { Space, SpaceSummary } from '../domain/space/space';
import type { NewThread, PlacedThread, Thread } from '../domain/thread/thread';

/** 서버가 준 값과, 다음에 바뀌었는지만 물을 때 보낼 표식. */
export interface Fetched<T> {
  readonly value: T;
  readonly etag?: string;
}

export const UNCHANGED = 'unchanged';
export type Unchanged = typeof UNCHANGED;

/**
 * 화면이 서버에 바라는 일. 웹에는 보고 댓글을 남기는 일만 있어서 화면과 서버 사이에 둘 업무 규칙이 없다.
 * 유스케이스 계층을 따로 두지 않고 화면이 이 포트를 바로 부른다.
 */
export interface Backend {
  readonly me: () => Promise<{ readonly login: string }>;
  readonly spaces: () => Promise<readonly SpaceSummary[]>;
  readonly space: (slug: string) => Promise<Space>;
  /** `version`을 생략하면 마지막 발행본이다. */
  readonly kit: (slug: string, version?: KitVersion) => Promise<Kit>;
  readonly flow: (
    id: string,
    options?: { readonly version?: number; readonly etag?: string },
  ) => Promise<Fetched<Flow> | Unchanged>;
  readonly versions: (flow: string) => Promise<readonly FlowVersion[]>;
  readonly threads: (flow: string, etag?: string) => Promise<Fetched<readonly Thread[]> | Unchanged>;
  /** 에이전트가 답했지만 해결하지 않은 대화. 볼 수 있는 모든 흐름에서 최신순으로 20개까지다. */
  readonly answeredThreads: () => Promise<readonly PlacedThread[]>;
  readonly openThread: (flow: string, thread: NewThread) => Promise<Thread>;
  readonly reply: (thread: string, body: string) => Promise<Thread>;
  readonly resolve: (thread: string) => Promise<Thread>;
  readonly reopen: (thread: string) => Promise<Thread>;
  readonly editComment: (comment: string, body: string) => Promise<Thread>;
  readonly deleteComment: (comment: string) => Promise<Thread>;
  readonly connections: () => Promise<readonly Connection[]>;
  readonly revokeConnection: (id: string) => Promise<void>;
  /** `img`에 넣을 주소. */
  readonly assetUrl: (asset: string) => string;
}
