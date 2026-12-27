import { useState } from 'react';
import { Link } from 'react-router';
import type { ApiErrorKind } from '../../../../application/apiError';
import { errorKind } from '../../../../application/apiError';
import { elementName, elementOf } from '../../../../domain/flow/describe';
import type { Flow } from '../../../../domain/flow/flow';
import { nodeOf } from '../../../../domain/flow/flow';
import type { Kit } from '../../../../domain/kit/kit';
import type { Anchor, Comment, Thread, ThreadStatus } from '../../../../domain/thread/thread';
import { writtenBy } from '../../../../domain/thread/thread';
import { useBackend } from '../common/BackendContext';
import { ConfirmDialog } from '../common/ConfirmDialog';
import type { IconName } from '../common/Icon';
import { Icon } from '../common/Icon';
import { failureText, When, Who } from '../common/parts';
import { useSession } from '../common/session';
import { CommentForm } from './CommentForm';

const statuses: Readonly<Record<ThreadStatus, { name: string; tone: string; icon: IconName }>> = {
  OPEN: { name: '열림', tone: 'plain', icon: 'comment' },
  ANSWERED: { name: '답변함', tone: 'agent', icon: 'system' },
  RESOLVED: { name: '해결', tone: 'ok', icon: 'check' },
};

export function ThreadCard({
  thread,
  flow,
  kit,
  onChange,
  onOpen,
}: {
  readonly thread: Thread;
  readonly flow: Flow;
  readonly kit: Kit | undefined;
  readonly onChange: (thread: Thread) => void;
  readonly onOpen: (node: string, el?: string) => void;
}) {
  const backend = useBackend();
  const { report } = useSession();
  const [replying, setReplying] = useState(false);
  const [failure, setFailure] = useState<ApiErrorKind>();
  const status = statuses[thread.status];

  const run = async (request: Promise<Thread>) => {
    setFailure(undefined);
    try {
      onChange(await request);
    } catch (error) {
      report(error);
      setFailure(errorKind(error));
    }
  };

  return (
    <article className="thread" data-status={thread.status}>
      <header>
        <AnchorLink anchor={thread.anchor} flow={flow} kit={kit} onOpen={onOpen} />
        <span className="badge" data-tone={status.tone}>
          <Icon name={status.icon} size={13} />
          {status.name}
        </span>
      </header>
      <Drift thread={thread} flow={flow} />
      <ul>
        {thread.comments.map((comment) => (
          <li key={comment.id}>
            <CommentView comment={comment} onRun={run} onChange={onChange} />
          </li>
        ))}
      </ul>
      {failure !== undefined && (
        <p className="error" role="alert">
          바꾸지 못했습니다. {failureText(failure)}
        </p>
      )}
      {replying ? (
        <CommentForm
          draftKey={`reply ${thread.id}`}
          label="답글"
          submit="답글 달기"
          onCancel={() => setReplying(false)}
          onSubmit={async (body) => {
            onChange(await backend.reply(thread.id, body));
            setReplying(false);
          }}
        />
      ) : (
        <div className="actions">
          <button type="button" onClick={() => setReplying(true)}>
            답글
          </button>
          {thread.status === 'RESOLVED' ? (
            <button type="button" onClick={() => void run(backend.reopen(thread.id))}>
              다시 열기
            </button>
          ) : (
            <button type="button" onClick={() => void run(backend.resolve(thread.id))}>
              <Icon name="check" />
              해결
            </button>
          )}
        </div>
      )}
    </article>
  );
}

function AnchorLink({
  anchor,
  flow,
  kit,
  onOpen,
}: {
  readonly anchor: Anchor;
  readonly flow: Flow;
  readonly kit: Kit | undefined;
  readonly onOpen: (node: string, el?: string) => void;
}) {
  if (anchor.node === undefined) return <strong>흐름 전체</strong>;
  const node = nodeOf(flow, anchor.node);
  if (node === undefined) return <strong>{[anchor.node, anchor.el].filter(Boolean).join(' › ')}</strong>;
  const element = elementOf(flow.bodies.get(node.id), anchor.el);
  const inner = element === undefined ? anchor.el : elementName(element, kit);
  return (
    <button type="button" className="link" onClick={() => onOpen(node.id, element?.el)}>
      {inner === undefined ? node.name : `${node.name} › ${inner}`}
    </button>
  );
}

/** 댓글을 단 자리가 그 뒤로 달라졌으면 알리고 그때 화면으로 가는 길을 준다. */
function Drift({ thread: { anchor, target }, flow }: { readonly thread: Thread; readonly flow: Flow }) {
  if (target === 'SAME') return null;
  const search = new URLSearchParams({ version: String(anchor.version) });
  if (anchor.node !== undefined) search.set('node', anchor.node);
  if (anchor.el !== undefined) search.set('el', anchor.el);
  return (
    <p className="drift">
      <Icon name="history" />
      {target === 'DELETED'
        ? '댓글을 단 자리가 지워졌습니다.'
        : '댓글을 단 뒤로 이 자리가 바뀌었습니다.'}{' '}
      {anchor.version === flow.version ? (
        <span>지금 보는 화면이 댓글을 단 버전입니다.</span>
      ) : (
        <Link to={`/flows/${encodeURIComponent(flow.id)}?${search.toString()}`}>
          그때 화면 보기 (버전 {anchor.version})
        </Link>
      )}
    </p>
  );
}

function CommentView({
  comment,
  onRun,
  onChange,
}: {
  readonly comment: Comment;
  readonly onRun: (request: Promise<Thread>) => Promise<void>;
  readonly onChange: (thread: Thread) => void;
}) {
  const backend = useBackend();
  const { login } = useSession();
  const [editing, setEditing] = useState(false);
  const [deleting, setDeleting] = useState(false);
  return (
    <div className="comment">
      <p className="comment-head">
        <Who by={comment.by} />{' '}
        <span className="quiet">
          <When at={comment.at} />
          {comment.editedAt !== undefined && ' · 고침'}
        </span>
        {writtenBy(comment, login) && !editing && (
          <span className="comment-tools">
            <button type="button" className="link" onClick={() => setEditing(true)}>
              고치기
            </button>
            <button type="button" className="link" onClick={() => setDeleting(true)}>
              지우기
            </button>
          </span>
        )}
      </p>
      {editing ? (
        <CommentForm
          draftKey={`edit ${comment.id}`}
          label="댓글 고치기"
          submit="고치기"
          initial={comment.body}
          onCancel={() => setEditing(false)}
          onSubmit={async (body) => {
            onChange(await backend.editComment(comment.id, body));
            setEditing(false);
          }}
        />
      ) : (
        <p className="comment-body">{comment.body}</p>
      )}
      {deleting && (
        <ConfirmDialog
          title="댓글을 지울까요?"
          confirm="지우기"
          onConfirm={() => void onRun(backend.deleteComment(comment.id))}
          onClose={() => setDeleting(false)}
        >
          지운 댓글은 되돌릴 수 없습니다. 마지막 댓글을 지우면 대화도 없어집니다.
        </ConfirmDialog>
      )}
    </div>
  );
}
