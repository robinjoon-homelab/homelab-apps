import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useLayoutEffect,
  useState,
  type ReactNode,
} from 'react';
import type { Anchor } from '../../../../domain/thread/thread';

export type CommentTarget =
  { documentId: string; anchor: Anchor } | { documentId: string; threadId: string; commentId?: string };

type Draft = { body: string; busy: boolean; failed: boolean };
type Entry = Draft & { target: CommentTarget };
type Drafts = ReadonlyMap<string, Entry>;

export function commentKey(target: CommentTarget): string {
  if ('anchor' in target) {
    const anchor = target.anchor;
    const key = [target.documentId, 'new', anchor.kind];
    switch (anchor.kind) {
      case 'document':
        return JSON.stringify(key);
      case 'block':
        return JSON.stringify([...key, anchor.blockId, anchor.viewedStateId, anchor.quote]);
      case 'text':
        return JSON.stringify([...key, anchor.blockId, anchor.start, anchor.end, anchor.quote]);
      case 'cell':
        return JSON.stringify([...key, anchor.blockId, anchor.rowId, anchor.columnId, anchor.quote]);
    }
  }
  return JSON.stringify([target.documentId, 'thread', target.threadId, target.commentId]);
}

const Context = createContext<{
  drafts: Drafts;
  active: ReadonlySet<string>;
  register: (key: string) => () => void;
  change: (target: CommentTarget, draft: Draft | null) => void;
} | null>(null);

// One signed-in tab owns the drafts, independently of which drawer, filter or thread is mounted.
export function CommentDraftsProvider({ children }: { children: ReactNode }) {
  const [drafts, setDrafts] = useState<Drafts>(new Map());
  // Multiple rail views may render the same draft. Closing one must not expose the other's delete action.
  const [editors, setEditors] = useState<ReadonlyMap<symbol, string>>(new Map());
  const register = useCallback((key: string) => {
    const id = Symbol();
    setEditors((current) => new Map(current).set(id, key));
    return () =>
      setEditors((current) => {
        const next = new Map(current);
        next.delete(id);
        return next;
      });
  }, []);
  const change = (target: CommentTarget, draft: Draft | null) => {
    setDrafts((current) => {
      const next = new Map(current);
      if (draft === null) next.delete(commentKey(target));
      else next.set(commentKey(target), { target, ...draft });
      return next;
    });
  };
  const unsent = drafts.size > 0;
  useEffect(() => {
    if (!unsent) return;
    const warn = (event: BeforeUnloadEvent) => event.preventDefault();
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [unsent]);
  return (
    <Context value={{ drafts, change, register, active: new Set(editors.values()) }}>{children}</Context>
  );
}

export function useCommentDraft(target: CommentTarget | undefined, initial: string) {
  const context = useContext(Context);
  const [local, setLocal] = useState<Draft | null>(null);
  const key = target && commentKey(target);
  const register = context?.register;
  useLayoutEffect(() => (key ? register?.(key) : undefined), [key, register]);
  const saved = context && key ? context.drafts.get(key) : local;
  const draft = saved ?? { body: initial, busy: false, failed: false };
  const change = (value: Draft | null) => {
    if (context && target) context.change(target, value);
    else setLocal(value);
  };
  return { draft, change };
}

export function OtherCommentDrafts({ documentId, readOnly }: { readOnly: boolean; documentId: string }) {
  const context = useContext(Context);
  if (!context) return null;
  const parked = [...context.drafts].filter(
    ([key, item]) => item.target.documentId === documentId && !context.active.has(key),
  );
  if (!parked.length) return null;
  return (
    <details className="small">
      <summary>다른 위치에 작성 중인 댓글 {parked.length}개</summary>
      <p>원래 위치나 스레드를 다시 열면 이어 쓸 수 있습니다. 이 탭을 닫기 전에 필요한 입력을 복사하세요.</p>
      {parked.map(([key, item], index) => (
        <div key={key}>
          <textarea className="textarea" aria-label={`보관한 댓글 ${index + 1}`} value={item.body} readOnly />
          <button
            type="button"
            className="btn btn-small"
            aria-label={`보관한 댓글 ${index + 1} 초안 삭제`}
            disabled={readOnly || item.busy}
            onClick={() => {
              if (window.confirm(`보관한 댓글 ${index + 1}의 초안을 지울까요?`))
                context.change(item.target, null);
            }}
          >
            초안 삭제
          </button>
        </div>
      ))}
    </details>
  );
}
