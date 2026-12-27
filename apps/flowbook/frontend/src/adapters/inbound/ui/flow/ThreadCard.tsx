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
import { editDraft, forgetDraft, replyDraft, savedDraft, useDraft } from './drafts';

const statuses: Readonly<Record<ThreadStatus, { name: string; tone: string; icon: IconName }>> = {
  OPEN: { name: '열림', tone: 'plain', icon: 'comment' },
  ANSWERED: { name: '답변함', tone: 'agent', icon: 'system' },
  RESOLVED: { name: '해결함', tone: 'ok', icon: 'check' },
};

export function ThreadCard({
  thread,
  flow,
  kit,
  onChange,
  onSettle,
  onWriting,
  onOpen,
}: {
  readonly thread: Thread;
  readonly flow: Flow;
  readonly kit: Kit | undefined;
  readonly onChange: (thread: Thread) => void;
  /** 이 대화를 해결했다. 카드를 그 자리에 남겨 두게 한다. */
  readonly onSettle: () => void;
  readonly onWriting: (draft: string, writing: boolean) => void;
  readonly onOpen: (node: string, el?: string) => void;
}) {
  const backend = useBackend();
  const { report } = useSession();
  const draftName = replyDraft(thread);
  const [replying, setReplying] = useState(() => savedDraft(flow.id, draftName) !== undefined);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<ApiErrorKind>();
  const status = statuses[thread.status];

  const run = async (request: () => Promise<Thread>) => {
    if (busy) return;
    setBusy(true);
    setFailure(undefined);
    try {
      onChange(await request());
    } catch (error) {
      report(error);
      setFailure(errorKind(error));
    }
    setBusy(false);
  };
  const reply = (open: boolean) => {
    if (!open) forgetDraft(flow.id, draftName);
    setReplying(open);
    onWriting(draftName, open);
  };

  return (
    <article className="thread" data-status={thread.status} aria-busy={busy}>
      <header>
        <AnchorLink anchor={thread.anchor} flow={flow} kit={kit} onOpen={onOpen} />
        <span className="thread-status">
          <span className="badge" data-tone={status.tone}>
            <Icon name={status.icon} size={13} />
            {status.name}
          </span>
          {/* 해결 버튼이 있던 자리에 두면 두 번 누를 때 해결이 되돌려진다. */}
          {thread.status === 'RESOLVED' && (
            <button
              type="button"
              className="link"
              disabled={busy}
              onClick={() => void run(() => backend.reopen(thread.id))}
            >
              다시 열기
            </button>
          )}
        </span>
      </header>
      <Drift thread={thread} flow={flow} />
      <ul>
        {thread.comments.map((comment) => (
          <li key={comment.id}>
            <CommentView
              comment={comment}
              flow={flow.id}
              busy={busy}
              onRun={run}
              onChange={onChange}
              onWriting={onWriting}
            />
          </li>
        ))}
      </ul>
      <Answers thread={thread} flow={flow} />
      {failure !== undefined && (
        <p className="error" role="alert">
          바꾸지 못했습니다. {failureText(failure)}
        </p>
      )}
      {replying ? (
        <DraftForm
          flow={flow.id}
          name={draftName}
          label="답글"
          submit="답글 달기"
          onCancel={() => reply(false)}
          onSubmit={async (body) => {
            onChange(await backend.reply(thread.id, body));
            reply(false);
          }}
        />
      ) : (
        <div className="actions">
          <button type="button" disabled={busy} onClick={() => reply(true)}>
            답글
          </button>
          {thread.status === 'RESOLVED' ? (
            <span className="settled">
              <Icon name="check" />
              해결했습니다
            </span>
          ) : (
            <button
              type="button"
              disabled={busy}
              onClick={() => {
                onSettle();
                void run(() => backend.resolve(thread.id));
              }}
            >
              <Icon name="check" />
              해결
            </button>
          )}
        </div>
      )}
    </article>
  );
}

/** 쓰던 글을 이 탭에 남기는 답글과 고치기 칸. */
function DraftForm({
  flow,
  name,
  initial,
  ...form
}: {
  readonly flow: string;
  readonly name: string;
  readonly initial?: string;
  readonly label: string;
  readonly submit: string;
  readonly onCancel: () => void;
  readonly onSubmit: (body: string) => Promise<void>;
}) {
  const [draft, setDraft] = useDraft(flow, name, initial);
  return <CommentForm {...form} body={draft.body} onWrite={(body) => setDraft({ body })} />;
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

/** 에이전트가 이 대화에 답해 고친 버전. 무엇이 달라졌는지 그 자리에서 볼 수 있다. */
function Answers({ thread: { anchor, answers }, flow }: { readonly thread: Thread; readonly flow: Flow }) {
  if (answers.length === 0) return null;
  return (
    <p className="answers-in quiet">
      고친 버전:{' '}
      {answers.map((version, index) => (
        <span key={version}>
          {index > 0 && ', '}
          <Link to={addressAt(flow, anchor, version)}>버전 {version}</Link>
        </span>
      ))}
    </p>
  );
}

function addressAt(flow: Flow, anchor: Anchor, version: number): string {
  const search = new URLSearchParams();
  if (version !== flow.latest) search.set('version', String(version));
  if (anchor.node !== undefined) search.set('node', anchor.node);
  if (anchor.el !== undefined) search.set('el', anchor.el);
  const query = search.toString();
  return `/flows/${encodeURIComponent(flow.id)}${query === '' ? '' : `?${query}`}`;
}

/** 댓글을 단 자리가 그 뒤로 달라졌으면 알리고 그때 화면으로 가는 길을 준다. */
function Drift({ thread: { anchor, target }, flow }: { readonly thread: Thread; readonly flow: Flow }) {
  if (target === 'SAME') return null;
  return (
    <p className="drift">
      <Icon name="history" />
      {target === 'DELETED'
        ? '댓글을 단 자리가 지워졌습니다.'
        : '댓글을 단 뒤로 이 자리가 바뀌었습니다.'}{' '}
      {anchor.version === flow.version ? (
        <span>지금 보는 화면이 댓글을 단 버전입니다.</span>
      ) : (
        <Link to={addressAt(flow, anchor, anchor.version)}>그때 화면 보기 (버전 {anchor.version})</Link>
      )}
    </p>
  );
}

function CommentView({
  comment,
  flow,
  busy,
  onRun,
  onChange,
  onWriting,
}: {
  readonly comment: Comment;
  readonly flow: string;
  readonly busy: boolean;
  readonly onRun: (request: () => Promise<Thread>) => Promise<void>;
  readonly onChange: (thread: Thread) => void;
  readonly onWriting: (draft: string, writing: boolean) => void;
}) {
  const backend = useBackend();
  const { login } = useSession();
  const draftName = editDraft(comment);
  const [editing, setEditing] = useState(() => savedDraft(flow, draftName) !== undefined);
  const [deleting, setDeleting] = useState(false);
  const edit = (open: boolean) => {
    if (!open) forgetDraft(flow, draftName);
    setEditing(open);
    onWriting(draftName, open);
  };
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
            <button type="button" className="link" disabled={busy} onClick={() => edit(true)}>
              고치기
            </button>
            <button type="button" className="link" disabled={busy} onClick={() => setDeleting(true)}>
              지우기
            </button>
          </span>
        )}
      </p>
      {editing ? (
        <DraftForm
          flow={flow}
          name={draftName}
          label="댓글 고치기"
          submit="고치기"
          initial={comment.body}
          onCancel={() => edit(false)}
          onSubmit={async (body) => {
            onChange(await backend.editComment(comment.id, body));
            edit(false);
          }}
        />
      ) : (
        <p className="comment-body">{comment.body}</p>
      )}
      {deleting && (
        <ConfirmDialog
          title="댓글을 지울까요?"
          confirm="지우기"
          onConfirm={() => void onRun(() => backend.deleteComment(comment.id))}
          onClose={() => setDeleting(false)}
        >
          지운 댓글은 되돌릴 수 없습니다. 마지막 댓글을 지우면 대화도 없어집니다.
        </ConfirmDialog>
      )}
    </div>
  );
}
