import { useState } from 'react';
import { Link } from 'react-router';
import { elementName, elementOf } from '../../../../domain/flow/describe';
import type { Flow, FlowNode } from '../../../../domain/flow/flow';
import type { Kit } from '../../../../domain/kit/kit';
import type { NewThread, Thread } from '../../../../domain/thread/thread';
import { byUrgency, withThread } from '../../../../domain/thread/thread';
import { useBackend } from '../common/BackendContext';
import { Ready } from '../common/parts';
import type { Resource } from '../common/useResource';
import { CommentForm } from './CommentForm';
import { ThreadCard } from './ThreadCard';

export interface ThreadPanelProps {
  readonly flow: Flow;
  readonly kit: Kit | undefined;
  readonly node: FlowNode | undefined;
  readonly el: string | undefined;
  readonly threads: Resource<readonly Thread[]>;
  readonly onOpen: (node: string, el?: string) => void;
}

export function ThreadPanel({ flow, kit, node, el, threads, onOpen }: ThreadPanelProps) {
  const [here, setHere] = useState(false);
  const [resolved, setResolved] = useState(false);
  const change = (thread: Thread) => threads.update((list) => withThread(list, thread));
  return (
    <div className="threads">
      {flow.version === flow.latest ? (
        <Composer flow={flow} kit={kit} node={node} el={el} onOpened={change} />
      ) : (
        <p className="quiet">
          예전 버전에는 새 댓글을 달 수 없습니다.{' '}
          <Link to={`/flows/${encodeURIComponent(flow.id)}`}>지금 버전으로 가기</Link>
        </p>
      )}
      <Ready resource={threads} what="댓글">
        {(all) => {
          const near = all.filter((thread) => !here || thread.anchor.node === node?.id);
          const shown = byUrgency(near.filter((thread) => resolved || thread.status !== 'RESOLVED'));
          const hidden = near.length - shown.length;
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
                      <ThreadCard thread={thread} flow={flow} kit={kit} onChange={change} onOpen={onOpen} />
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

type Target = 'el' | 'node' | 'flow';

function Composer({
  flow,
  kit,
  node,
  el,
  onOpened,
}: Pick<ThreadPanelProps, 'flow' | 'kit' | 'node' | 'el'> & { readonly onOpened: (thread: Thread) => void }) {
  const backend = useBackend();
  const element = elementOf(flow.bodies.get(node?.id ?? ''), el);
  const [chosen, setChosen] = useState<Target>();
  const usual: Target = element !== undefined ? 'el' : node !== undefined ? 'node' : 'flow';
  // 고른 요소나 노드가 없어졌으면 처음 정한 대상으로 돌아간다.
  const target = chosen === 'el' && element === undefined ? usual : (chosen ?? usual);
  const open = async (body: string) => {
    const place: Partial<NewThread> = {
      ...(target !== 'flow' && node !== undefined && { node: node.id }),
      ...(target === 'el' && element !== undefined && { el: element.el }),
    };
    onOpened(await backend.openThread(flow.id, { version: flow.version, body, ...place }));
  };
  return (
    <CommentForm draftKey={`new ${flow.id}`} label="새 댓글" submit="댓글 달기" onSubmit={open}>
      <label className="picker">
        대상
        <select value={target} onChange={(event) => setChosen(event.target.value as Target)}>
          {element !== undefined && <option value="el">요소: {elementName(element, kit)}</option>}
          {node !== undefined && <option value="node">노드: {node.name}</option>}
          <option value="flow">흐름 전체</option>
        </select>
      </label>
    </CommentForm>
  );
}
