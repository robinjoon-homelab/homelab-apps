import { useState } from 'react';
import type { CommentTarget } from '../../../../domain/thread/target';
import type { Comment, Thread } from '../../../../domain/thread/thread';

export interface Draft {
  readonly body: string;
  /** 새 댓글에만 있다. 글을 쓰기 시작할 때 고정한 자리다. */
  readonly target?: CommentTarget;
}

export const replyDraft = (thread: Thread) => `reply ${thread.id}`;
export const editDraft = (comment: Comment) => `edit ${comment.id}`;

type Drafts = Readonly<Record<string, Draft>>;

const nothing: Draft = { body: '' };
const storageKey = (flow: string) => `draft ${flow}`;

/** 쓰던 글을 흐름마다 이 탭에 남긴다. 예전 버전을 보고 오거나 새로 고쳐도 이어서 쓸 수 있다. */
export function useDraft(flow: string, name: string, initial = ''): readonly [Draft, (draft: Draft) => void] {
  const [draft, setDraft] = useState(() => savedDraft(flow, name) ?? { body: initial });
  const change = (next: Draft) => {
    setDraft(next);
    save(flow, name, next);
  };
  return [draft, change];
}

export function savedDraft(flow: string, name: string): Draft | undefined {
  return draftsOf(flow)[name];
}

export function forgetDraft(flow: string, name: string): void {
  save(flow, name, nothing);
}

/** 이 흐름에 쓰다 만 글의 이름들. */
export function draftNames(flow: string): readonly string[] {
  return Object.keys(draftsOf(flow));
}

function draftsOf(flow: string): Drafts {
  try {
    const saved: unknown = JSON.parse(window.sessionStorage.getItem(storageKey(flow)) ?? '{}');
    if (typeof saved !== 'object' || saved === null) return {};
    return Object.fromEntries(
      Object.entries(saved).filter(([, draft]) => typeof (draft as Partial<Draft> | null)?.body === 'string'),
    );
  } catch {
    // 저장소를 쓸 수 없으면 이 화면을 여는 동안에만 글이 남는다.
    return {};
  }
}

function save(flow: string, name: string, draft: Draft): void {
  const others = Object.entries(draftsOf(flow)).filter(([other]) => other !== name);
  const next = Object.fromEntries(draft.body === '' ? others : [...others, [name, draft]]);
  try {
    if (Object.keys(next).length === 0) window.sessionStorage.removeItem(storageKey(flow));
    else window.sessionStorage.setItem(storageKey(flow), JSON.stringify(next));
  } catch {
    // 위와 같다.
  }
}
