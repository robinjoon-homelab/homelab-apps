import type { Stage } from '../flow/flow';

interface ThreadCounts {
  readonly openThreads: number;
  /** 에이전트가 답했지만 사람이 아직 해결하지 않은 스레드 수. */
  readonly answeredThreads: number;
}

export interface SpaceSummary extends ThreadCounts {
  readonly id: string;
  readonly slug: string;
  readonly name: string;
  readonly flows: number;
  readonly release?: number;
}

export interface FlowSummary extends ThreadCounts {
  readonly id: string;
  readonly path: string;
  readonly title: string;
  readonly stage: Stage;
  readonly version: number;
  readonly updatedAt: string;
  readonly updatedBy?: { readonly login: string; readonly client?: string };
}

export interface Space {
  readonly id: string;
  readonly slug: string;
  readonly name: string;
  readonly remotes: readonly string[];
  readonly release?: number;
  readonly draftChanged: boolean;
  readonly flows: readonly FlowSummary[];
}
