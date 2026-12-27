import type { ReactNode } from 'react';
import { useEffect, useRef } from 'react';
import { elementOf } from '../../../../domain/flow/describe';
import type { Flow } from '../../../../domain/flow/flow';
import { nodeOf } from '../../../../domain/flow/flow';
import type { NotedFinding, PointsToReview } from '../../../../domain/flow/review';
import { describePlace, explain, ruleName } from '../../../../domain/flow/words';
import type { Kit } from '../../../../domain/kit/kit';
import { partOf } from '../../../../domain/kit/kit';
import type { IconName } from '../common/Icon';
import { Icon } from '../common/Icon';
import { countByKind, FindingBadge } from './FindingBadge';

type Open = (node: string, el?: string) => void;

/** 규칙이 찾은 것. 어느 폭과 보기에서도 수가 보이도록 머리글에 둔다. */
export function FindingsMenu({
  flow,
  findings,
  onOpen,
}: {
  readonly flow: Flow;
  readonly findings: readonly NotedFinding[];
  readonly onOpen: Open;
}) {
  if (findings.length === 0) {
    return (
      <span className="badge" data-tone="ok">
        <Icon name="check" size={13} />
        지적 없음
      </span>
    );
  }
  return (
    <Menu icon="warning" label={`지적 ${findings.length}`} tone="warn" detail={countByKind(findings)}>
      <ul>
        {findings.map((finding, index) => {
          const [node, inner] = finding.at;
          const el = elementOf(flow.bodies.get(node ?? ''), inner)?.el;
          return (
            <Item
              key={index}
              name={describePlace(finding, flow)}
              onOpen={nodeOf(flow, node) === undefined ? undefined : () => onOpen(node ?? '', el)}
            >
              <FindingBadge kind={finding.kind} /> {explain(finding, flow)}
            </Item>
          );
        })}
      </ul>
    </Menu>
  );
}

/** 규칙은 통과했지만 사람이 판단해야 하는 것. 노드를 하나씩 열지 않아도 흐름 전체를 훑을 수 있다. */
export function ReviewMenu({
  flow,
  kit,
  points,
  onOpen,
}: {
  readonly flow: Flow;
  readonly kit: Kit | undefined;
  readonly points: PointsToReview;
  readonly onOpen: Open;
}) {
  const { images, exceptions, skips } = points;
  const count = images.length + exceptions.length + skips.length;
  if (count === 0) return <span className="badge">사람이 볼 곳 없음</span>;
  const partName = (id: string) => partOf(kit, id)?.name ?? id;
  return (
    <Menu
      icon="eye"
      label={`사람이 볼 곳 ${count}`}
      tone="plain"
      detail={`이미지가 있는 화면 ${images.length}, 직접 그린 것 ${exceptions.length}, 건너뛴 검사 ${skips.length}`}
    >
      {images.length > 0 && (
        <section>
          <h3>이미지가 있는 화면 {images.length}</h3>
          <ul>
            {images.map(({ node, images: shown, total }) => (
              <Item key={node.id} name={node.name} onOpen={() => onOpen(node.id)}>
                {total}개 가운데 이미지 {shown}개
              </Item>
            ))}
          </ul>
        </section>
      )}
      {exceptions.length > 0 && (
        <section>
          <h3>직접 그린 것 {exceptions.length}</h3>
          <ul>
            {exceptions.map(({ node, exception }) => (
              <Item
                key={`${node.id}/${exception.el}`}
                name={`${node.name} › ${exception.el}`}
                onOpen={() => onOpen(node.id, exception.el)}
              >
                {exception.reason === '' ? '이유가 적혀 있지 않습니다.' : exception.reason}
                <span className="quiet">
                  {exception.tried.length === 0
                    ? '살펴본 부품이 적혀 있지 않습니다.'
                    : `살펴본 부품: ${exception.tried.map(partName).join(', ')}`}
                </span>
              </Item>
            ))}
          </ul>
        </section>
      )}
      {skips.length > 0 && (
        <section>
          <h3>건너뛴 검사 {skips.length}</h3>
          <ul>
            {skips.map(({ node, rule, reason }) => (
              <Item key={`${node.id}/${rule}`} name={node.name} onOpen={() => onOpen(node.id)}>
                {ruleName(rule, flow)}
                <span className="quiet">
                  {reason === '' ? '이유가 적혀 있지 않습니다.' : `이유: ${reason}`}
                </span>
              </Item>
            ))}
          </ul>
        </section>
      )}
    </Menu>
  );
}

function Menu({
  icon,
  label,
  tone,
  detail,
  children,
}: {
  readonly icon: IconName;
  readonly label: string;
  readonly tone: 'warn' | 'plain';
  readonly detail: string;
  readonly children: ReactNode;
}) {
  const menu = useRef<HTMLDetailsElement>(null);
  // 초점이 어디에 있든 닫히도록 문서 전체에서 듣는다.
  useEffect(() => {
    const pressed = (event: PointerEvent) => {
      const { current } = menu;
      if (current?.open === true && !event.composedPath().includes(current)) current.open = false;
    };
    const keyed = (event: KeyboardEvent) => {
      const { current } = menu;
      if (event.key !== 'Escape' || current?.open !== true) return;
      current.open = false;
      current.querySelector('summary')?.focus();
    };
    document.addEventListener('pointerdown', pressed);
    document.addEventListener('keydown', keyed);
    return () => {
      document.removeEventListener('pointerdown', pressed);
      document.removeEventListener('keydown', keyed);
    };
  }, []);
  return (
    <details ref={menu} className="menu" name="flow-menu">
      <summary data-tone={tone} title={detail}>
        <Icon name={icon} />
        {label}
      </summary>
      <div className="menu-body">{children}</div>
    </details>
  );
}

function Item({
  name,
  onOpen,
  children,
}: {
  readonly name: string;
  /** 갈 곳이 없으면 이름만 보인다. */
  readonly onOpen: (() => void) | undefined;
  readonly children: ReactNode;
}) {
  return (
    <li>
      {onOpen === undefined ? (
        <strong>{name}</strong>
      ) : (
        <button
          type="button"
          className="link"
          onClick={(event) => {
            event.currentTarget.closest('details')?.removeAttribute('open');
            onOpen();
          }}
        >
          {name}
        </button>
      )}
      <span className="menu-words">{children}</span>
    </li>
  );
}
