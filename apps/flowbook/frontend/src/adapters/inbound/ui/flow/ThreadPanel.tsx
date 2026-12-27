import { useState } from 'react';
import { Link } from 'react-router';
import type { Flow, FlowNode } from '../../../../domain/flow/flow';
import type { Kit } from '../../../../domain/kit/kit';
import { sameTarget, targetName } from '../../../../domain/thread/target';
import type { Thread, ThreadStatus } from '../../../../domain/thread/thread';
import { byUrgency, withThread } from '../../../../domain/thread/thread';
import { useBackend } from '../common/BackendContext';
import { Ready } from '../common/parts';
import type { Resource } from '../common/useResource';
import { CommentForm } from './CommentForm';
import { draftNames, editDraft, replyDraft } from './drafts';
import { ThreadCard } from './ThreadCard';
import type { Composer } from './useComposer';

export interface ThreadPanelProps {
  readonly flow: Flow;
  readonly kit: Kit | undefined;
  readonly node: FlowNode | undefined;
  readonly composer: Composer;
  readonly threads: Resource<readonly Thread[]>;
  /** 지금 버전에서 보던 자리의 주소. */
  readonly latest: string;
  readonly onOpen: (node: string, el?: string) => void;
}

/** 이 노드를 보는 동안 해결한 대화와 그 전의 상태. */
interface Settled {
  readonly at: string | undefined;
  readonly was: ReadonlyMap<string, ThreadStatus>;
}

export function ThreadPanel(props: ThreadPanelProps) {
  const { flow, kit, node, composer, threads, latest, onOpen } = props;
  const [here, setHere] = useState(false);
  const [resolved, setResolved] = useState(false);
  const [settled, setSettled] = useState<Settled>({ at: node?.id, was: new Map() });
  const [writing, setWriting] = useState<ReadonlySet<string>>(() => new Set(draftNames(flow.id)));
  const { was } = settled;
  // 다른 노드로 가면 치운다. 돌아와도 다시 보이지 않는다.
  if (settled.at !== node?.id) setSettled({ at: node?.id, was: new Map() });

  const change = (thread: Thread) => threads.update((list) => withThread(list, thread));
  // 방금 해결한 카드를 바로 치우면 다음 카드가 그 자리로 올라와 두 번째 클릭을 받는다.
  const settle = (thread: Thread) =>
    setSettled({ at: node?.id, was: new Map([...was, [thread.id, was.get(thread.id) ?? thread.status]]) });
  const markWriting = (draft: string, open: boolean) =>
    setWriting((names) => new Set(open ? [...names, draft] : [...names].filter((other) => other !== draft)));
  const isWriting = (thread: Thread) =>
    writing.has(replyDraft(thread)) || thread.comments.some((comment) => writing.has(editDraft(comment)));

  return (
    <div className="threads">
      {flow.version === flow.latest ? (
        <NewThreadForm flow={flow} kit={kit} composer={composer} onOpened={change} />
      ) : (
        <p className="quiet">
          예전 버전에는 새 댓글을 달 수 없습니다. <Link to={latest}>지금 버전으로 가기</Link>
        </p>
      )}
      <Ready resource={threads} what="댓글">
        {(all) => {
          const wanted = (thread: Thread) =>
            (!here || thread.anchor.node === node?.id) && (resolved || thread.status !== 'RESOLVED');
          // 해결했거나 답글을 쓰고 있는 대화는 거르기나 새 내용 때문에 사라지지 않는다.
          const shown = byUrgency(
            all.filter((thread) => was.has(thread.id) || isWriting(thread) || wanted(thread)),
            (thread) => was.get(thread.id) ?? thread.status,
          );
          const hidden = all.filter(
            (thread) => thread.status === 'RESOLVED' && !shown.includes(thread),
          ).length;
          return (
            <>
              <div className="thread-filters">
                <label className="check">
                  <input type="checkbox" checked={here} onChange={(event) => setHere(event.target.checked)} />
                  이 노드만
                </label>
                <label className="check">
                  <input
                    type="checkbox"
                    checked={resolved}
                    onChange={(event) => setResolved(event.target.checked)}
                  />
                  해결한 댓글도
                </label>
              </div>
              {shown.length === 0 ? (
                <p className="quiet">
                  {all.length === 0 ? '아직 댓글이 없습니다.' : '여기에 보일 댓글이 없습니다.'}
                  {hidden > 0 && ` 해결한 댓글 ${hidden}개를 숨겼습니다.`}
                </p>
              ) : (
                <ul>
                  {shown.map((thread) => (
                    <li key={thread.id}>
                      <ThreadCard
                        thread={thread}
                        flow={flow}
                        kit={kit}
                        onChange={change}
                        onSettle={() => settle(thread)}
                        onWriting={markWriting}
                        onOpen={onOpen}
                      />
                    </li>
                  ))}
                </ul>
              )}
            </>
          );
        }}
      </Ready>
    </div>
  );
}

function NewThreadForm({
  flow,
  kit,
  composer,
  onOpened,
}: Pick<ThreadPanelProps, 'flow' | 'kit' | 'composer'> & { readonly onOpened: (thread: Thread) => void }) {
  const backend = useBackend();
  const { body, target, lost, options } = composer;
  const open = async (text: string) => {
    onOpened(await backend.openThread(flow.id, { version: flow.version, body: text, ...target }));
    composer.write('');
  };
  return (
    <CommentForm
      label="새 댓글"
      submit="댓글 달기"
      body={body}
      blocked={lost}
      onWrite={composer.write}
      onSubmit={open}
    >
      <label className="picker">
        대상
        <select
          value={lost ? '' : String(options.findIndex((option) => sameTarget(option, target)))}
          onChange={(event) => composer.choose(options[Number(event.target.value)] ?? {})}
        >
          {lost && (
            <option value="" disabled>
              대상을 다시 고르세요
            </option>
          )}
          {options.map((option, index) => (
            <option key={index} value={index}>
              {targetName(flow, kit, option)}
            </option>
          ))}
        </select>
      </label>
      {lost && (
        <p className="error" role="alert">
          댓글을 달던 자리({targetName(flow, kit, target)})가 없어졌습니다. 적은 글은 그대로 있습니다. 대상을
          다시 고른 뒤 보내세요.
        </p>
      )}
    </CommentForm>
  );
}
