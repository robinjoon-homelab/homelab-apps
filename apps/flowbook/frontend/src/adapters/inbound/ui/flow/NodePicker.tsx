import type { KeyboardEvent } from 'react';
import { useEffect, useId, useMemo, useRef, useState } from 'react';
import { nodesNamed } from '../../../../domain/flow/find';
import type { Flow, FlowNode } from '../../../../domain/flow/flow';
import { screenOf } from '../../../../domain/flow/flow';
import { kindName } from '../../../../domain/flow/words';
import type { IconName } from '../common/Icon';
import { Icon } from '../common/Icon';
import { kindIcons } from './GraphNode';

/** 이름을 적어 노드 하나를 고르는 칸. 비워 둔 채 아래 화살표를 누르면 모두 훑을 수 있다. */
export function NodePicker({
  flow,
  label,
  icon,
  value,
  onPick,
}: {
  readonly flow: Flow;
  readonly label: string;
  readonly icon?: IconName;
  /** 고른 노드. 적지 않는 동안 이름을 보인다. */
  readonly value: FlowNode | undefined;
  readonly onPick: (node: FlowNode) => void;
}) {
  const id = useId();
  const list = useRef<HTMLUListElement>(null);
  /** 적고 있는 글자. 적고 있지 않으면 없다. */
  const [text, setText] = useState<string>();
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const found = useMemo(() => (open ? nodesNamed(flow, text ?? '') : []), [flow, open, text]);
  const optionId = (index: number) => `${id}-${index}`;

  useEffect(() => {
    if (open) list.current?.querySelector('[aria-selected="true"]')?.scrollIntoView({ block: 'nearest' });
  }, [open, active]);

  const close = () => {
    setOpen(false);
    setText(undefined);
    setActive(0);
  };
  const pick = (node: FlowNode | undefined) => {
    if (node === undefined) return;
    close();
    onPick(node);
  };

  const keyed = (event: KeyboardEvent) => {
    // 한글을 조합하는 동안의 Enter와 화살표는 글자를 맺는 데 쓰인다.
    if (event.nativeEvent.isComposing) return;
    const keys: Record<string, () => void> = {
      ArrowDown: () => (open ? setActive((active + 1) % Math.max(1, found.length)) : setOpen(true)),
      ArrowUp: () => setActive((active - 1 + found.length) % Math.max(1, found.length)),
      Enter: () => pick(found[active]),
      Escape: close,
    };
    const act = keys[event.key];
    if (act === undefined || (!open && event.key !== 'ArrowDown')) return;
    event.preventDefault();
    act();
  };

  return (
    <div className="node-picker">
      {icon !== undefined && <Icon name={icon} size={15} />}
      <input
        type="text"
        role="combobox"
        aria-label={label}
        aria-expanded={open}
        aria-controls={`${id}-list`}
        aria-autocomplete="list"
        aria-activedescendant={open && found.length > 0 ? optionId(active) : undefined}
        placeholder={label}
        autoComplete="off"
        spellCheck={false}
        value={text ?? value?.name ?? ''}
        onChange={(event) => {
          setText(event.target.value);
          setActive(0);
          setOpen(true);
        }}
        onClick={() => setOpen(true)}
        onFocus={(event) => event.target.select()}
        onBlur={close}
        onKeyDown={keyed}
      />
      {open && (
        <div className="node-options">
          <ul ref={list} id={`${id}-list`} role="listbox" aria-label={label}>
            {found.map((node, index) => (
              <li
                key={node.id}
                id={optionId(index)}
                role="option"
                aria-selected={index === active}
                // 누르는 동안 초점이 칸을 떠나면 목록이 먼저 닫힌다.
                onPointerDown={(event) => event.preventDefault()}
                onClick={() => pick(node)}
              >
                <Icon name={kindIcons[node.kind]} size={14} />
                <span>
                  {node.name}
                  <small>
                    {kindName(node)}
                    {node.kind === 'STATE' && ` · ${screenOf(flow, node)?.name ?? ''}`}
                  </small>
                </span>
              </li>
            ))}
          </ul>
          {found.length === 0 && (
            <p className="quiet" role="status">
              그런 이름이 없습니다.
            </p>
          )}
        </div>
      )}
    </div>
  );
}
