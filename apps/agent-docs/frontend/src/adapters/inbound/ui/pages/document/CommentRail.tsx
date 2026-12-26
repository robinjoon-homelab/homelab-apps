import type { ReactNode } from 'react';
import type { Block } from '../../../../../domain/document/block';
import type { FlowAnchorTarget } from '../../../../../domain/flow/flowAnchorComparison';
import { flowAnchorLocation } from '../../../../../domain/flow/flowAnchorLocation';
import { canComment } from '../../../../../domain/space/permission';
import type { Anchor, Thread, ThreadFilter } from '../../../../../domain/thread/thread';
import { THREAD_FILTER_LABEL, anchorQuote, filterThreads } from '../../../../../domain/thread/thread';
import { commentKey, OtherCommentDrafts } from '../../app/CommentDrafts';
import { Icon } from '../../common/Icon';
import { CommentEditor } from './CommentEditor';
import { useDocumentPermission } from './DocumentPermissionContext';
import type { ThreadActions } from './ThreadCard';
import { ThreadCard } from './ThreadCard';
import { useFlowCommentTargets } from './useFlowCommentTargets';

const FILTERS: readonly ThreadFilter[] = ['open', 'all', 'detached'];

/**
 * Comments of a screen flow. With `flowScope` it lists only the open threads on that screen or element; without one,
 * the whole document by filter, where `detached` means threads whose screen was deleted.
 */
export function CommentRail({
  documentId,
  actionError,
  flowBlocks,
  flowTargetVersion,
  flowScope,
  historical,
  threadHeading,
  threads,
  filter,
  onFilter,
  pending,
  activeThreadId,
  login,
  mentionLogins,
  spaceSlug,
  actions,
  onActivate,
  onStart,
  onCancelPending,
  onDocumentComment,
}: {
  documentId: string;
  actionError?: string | null;
  flowBlocks: readonly Block[];
  flowTargetVersion?: number;
  flowScope?: string;
  historical?: boolean;
  threadHeading?: (thread: Thread, past?: readonly Block[], target?: FlowAnchorTarget) => ReactNode;
  threads: readonly Thread[];
  filter: ThreadFilter;
  onFilter: (filter: ThreadFilter) => void;
  pending: Anchor | null;
  activeThreadId: string | null;
  login: string;
  mentionLogins: readonly string[];
  spaceSlug: string;
  actions: ThreadActions;
  onActivate: (thread: Thread) => void;
  onStart: (body: string) => Promise<boolean>;
  onCancelPending: () => void;
  onDocumentComment: () => void;
}) {
  const commentable = canComment(useDocumentPermission());
  const targets = useFlowCommentTargets(threads, flowBlocks, flowTargetVersion);
  const onDeletedScreen = (thread: Thread) => targets.get(thread.id) === 'screenDeleted';
  const onDeletedTarget = (thread: Thread) =>
    onDeletedScreen(thread) || targets.get(thread.id) === 'elementDeleted';
  const available = threads.filter((thread) => {
    if (flowScope === undefined) return onDeletedScreen(thread) === (filter === 'detached');
    if (thread.anchor.kind === 'document' || thread.anchor.blockId !== flowScope) return false;
    return historical === true || (thread.status !== 'resolved' && !onDeletedTarget(thread));
  });
  const visible = filter === 'detached' ? available : filterThreads(available, filter);
  const newTarget = pending === null ? undefined : { documentId, anchor: pending };
  const listed = threads.filter((thread) => !onDeletedScreen(thread));
  const counts: Record<ThreadFilter, number> = {
    open: filterThreads(listed, 'open').length,
    all: listed.length,
    detached: threads.length - listed.length,
  };

  return (
    <aside className={`comment-rail${flowScope === undefined ? '' : ' is-flow-scoped'}`} aria-label="댓글">
      <div className="rail-top">
        <div className="rail-header">
          <div className="segmented" role="group" aria-label="댓글 필터">
            {FILTERS.map((option) => (
              <button
                key={option}
                type="button"
                aria-pressed={filter === option}
                onClick={() => onFilter(option)}
              >
                {THREAD_FILTER_LABEL[option]} {counts[option]}
              </button>
            ))}
          </div>
          <button
            type="button"
            className="icon-btn"
            onClick={onDocumentComment}
            disabled={!commentable}
            title="문서에 댓글"
            aria-label="문서에 댓글"
          >
            <Icon name="plus" />
          </button>
        </div>
        {!commentable && (
          <p className="small muted" role="status">
            댓글 작성 권한이 없습니다. 입력 중인 댓글은 복사해 두세요.
          </p>
        )}
        {actionError && (
          <p className="error-text" role="alert">
            {actionError} {commentable && '문제를 해결한 뒤 다시 시도하세요.'}
          </p>
        )}
        {flowScope === undefined && (
          <p className="flow-comments-hint">
            {filter === 'detached'
              ? '삭제된 화면에 달렸던 댓글입니다. 누르면 댓글이 달린 때의 화면을 보여 줍니다.'
              : '노란 앵커를 누르면 그 화면과 요소로 이동합니다. 삭제된 요소의 댓글은 여기에서만 보입니다.'}
          </p>
        )}
        {visible.length === 0 && pending === null ? (
          <p className="rail-empty faint small">
            {threads.length === 0
              ? commentable
                ? '댓글이 없습니다. 화면이나 요소를 선택하고 댓글을 남기세요.'
                : '아직 댓글이 없습니다.'
              : filter === 'detached'
                ? '분리된 댓글이 없습니다.'
                : '열린 댓글이 없습니다.'}
          </p>
        ) : null}
      </div>
      <OtherCommentDrafts readOnly={!commentable} documentId={documentId} />
      <div className="rail-list">
        {pending === null || !newTarget ? null : (
          <div className="rail-item">
            <article className="thread-card is-active is-pending">
              <header className="thread-head">
                <span className="thread-quote">
                  {pending.kind === 'document'
                    ? '문서 전체'
                    : pending.kind === 'block'
                      ? '블록'
                      : (anchorQuote(pending) ?? '')}
                </span>
              </header>
              <CommentEditor
                readOnly={!commentable}
                key={commentKey(newTarget)}
                target={newTarget}
                mentionLogins={mentionLogins}
                initial=""
                placeholder="댓글을 남기세요. @로 멘션 (⌘Enter)"
                submitLabel="댓글"
                autoFocus
                onSubmit={onStart}
                onCancel={onCancelPending}
              />
            </article>
          </div>
        )}
        {visible.map((thread) => {
          const location =
            thread.anchor.kind !== 'document'
              ? flowAnchorLocation(
                  flowBlocks,
                  thread.anchor.blockId,
                  thread.anchor.kind === 'block' ? thread.anchor.viewedStateId : undefined,
                )
              : undefined;
          const past = targets.snapshots[`${thread.documentId}:${thread.anchoredRevision}`];
          const target = targets.get(thread.id);
          return (
            <div className="rail-item" key={thread.id}>
              {threadHeading?.(thread, past, target)}
              <ThreadCard
                historical={historical}
                anchorText={
                  thread.anchor.kind === 'document'
                    ? '문서 전체'
                    : location?.kind === 'screen'
                      ? `${location.code} ${location.screenName} · 화면 전체`
                      : (location?.name ?? '삭제된 대상')
                }
                thread={
                  thread.anchor.kind === 'block'
                    ? {
                        ...thread,
                        resolution: { state: 'attached' },
                        anchor: {
                          ...thread.anchor,
                          quote: location?.description ?? '',
                        },
                      }
                    : thread
                }
                active={thread.id === activeThreadId}
                login={login}
                mentionLogins={mentionLogins}
                spaceSlug={spaceSlug}
                actions={onDeletedTarget(thread) ? { ...actions, suggest: undefined } : actions}
                onActivate={() => onActivate(thread)}
              />
            </div>
          );
        })}
      </div>
    </aside>
  );
}
