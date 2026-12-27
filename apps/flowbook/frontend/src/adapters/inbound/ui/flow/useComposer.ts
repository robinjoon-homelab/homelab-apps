import { useState } from 'react';
import { elementOf } from '../../../../domain/flow/describe';
import type { Flow, FlowNode } from '../../../../domain/flow/flow';
import type { CommentTarget } from '../../../../domain/thread/target';
import { sameTarget, targetExists } from '../../../../domain/thread/target';
import { useDraft } from './drafts';

export interface Composer {
  readonly body: string;
  readonly target: CommentTarget;
  /** 글을 쓰는 사이에 그 자리가 없어졌다. 새로 고르기 전에는 보내지 않는다. */
  readonly lost: boolean;
  readonly options: readonly CommentTarget[];
  readonly write: (body: string) => void;
  /** 사람이 대상을 직접 바꾼다. */
  readonly choose: (target: CommentTarget) => void;
  /** 요소 고르기로 댓글을 달 요소를 눌렀다. */
  readonly aim: (target: CommentTarget) => void;
}

/**
 * 새 댓글의 글과 대상. 쓰기 전에는 보고 있는 자리를 따라가고, 쓰기 시작하면 그 자리에 고정한다.
 * 시안을 따라가거나 새 버전이 와도 글이 엉뚱한 자리에 달리지 않는다.
 */
export function useComposer(flow: Flow, node: FlowNode | undefined, el: string | undefined): Composer {
  const [draft, setDraft] = useDraft(flow.id, 'new');
  const [chosen, setChosen] = useState<{ readonly target: CommentTarget; readonly from: CommentTarget }>();
  const place: CommentTarget = node === undefined ? {} : { node: node.id };
  const element = elementOf(flow.bodies.get(node?.id ?? ''), el);
  const here: CommentTarget = element === undefined ? place : { ...place, el: element.el };
  const writing = draft.body !== '';

  // 직접 고른 대상은 다른 요소를 고르거나 다른 노드로 가면 놓는다. 흐름 전체는 노드를 옮겨도 그대로 둔다.
  const holds =
    chosen !== undefined &&
    chosen.from.el === here.el &&
    (chosen.target.node === undefined || chosen.from.node === here.node) &&
    targetExists(flow, chosen.target);
  const target = writing ? (draft.target ?? here) : holds ? chosen.target : here;
  const candidates = [here, place, {}, target].filter((candidate) => targetExists(flow, candidate));

  return {
    body: draft.body,
    target,
    lost: !targetExists(flow, target),
    options: candidates.filter(
      (candidate, index) => candidates.findIndex((other) => sameTarget(other, candidate)) === index,
    ),
    write: (body) => setDraft(body === '' ? { body } : { body, target }),
    choose: (next) => {
      if (writing) setDraft({ body: draft.body, target: next });
      else setChosen({ target: next, from: here });
    },
    aim: (next) => {
      if (writing) setDraft({ body: draft.body, target: next });
      else setChosen(undefined);
    },
  };
}
