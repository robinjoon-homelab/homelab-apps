import type { Flow, FlowNode } from './flow';

/** 띄어쓰기와 대소문자가 달라도 같은 이름으로 본다. */
const plain = (text: string) => text.normalize('NFC').toLocaleLowerCase('ko').replace(/\s+/g, '');

/** 이름에 [text]가 든 노드. 그 글자로 시작하는 것을 앞에 둔다. 비어 있으면 모두 준다. */
export function nodesNamed(flow: Flow, text: string): readonly FlowNode[] {
  const wanted = plain(text);
  const found = flow.nodes.filter((node) => plain(node.name).includes(wanted));
  const starts = (node: FlowNode) => (plain(node.name).startsWith(wanted) ? 0 : 1);
  return found.toSorted((a, b) => starts(a) - starts(b));
}
