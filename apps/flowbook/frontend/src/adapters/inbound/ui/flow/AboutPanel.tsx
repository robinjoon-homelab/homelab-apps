import { Link } from 'react-router';
import type { Body, Flow, FlowElement, FlowNode, Transition } from '../../../../domain/flow/flow';
import { incoming, nodeOf, shownElements } from '../../../../domain/flow/flow';
import type { NotedFinding } from '../../../../domain/flow/review';
import { exceptionsIn, imagesIn } from '../../../../domain/flow/review';
import { elementName, elementOf, transitionsOf } from '../../../../domain/flow/describe';
import {
  describePlace,
  explain,
  findingsAt,
  frames,
  kindName,
  nodeName,
  openings,
  outcomes,
  roleName,
  ruleName,
  transitionLabel,
  triggers,
} from '../../../../domain/flow/words';
import type { Kit } from '../../../../domain/kit/kit';
import { partOf } from '../../../../domain/kit/kit';
import { stateNames } from '../../../../domain/kit/sample';
import { Icon } from '../common/Icon';
import { preparedKit } from '../look/preparedKit';
import { FindingBadge } from './FindingBadge';
import { kindIcons, triggerIcons } from './GraphNode';

export interface AboutPanelProps {
  readonly flow: Flow;
  readonly kit: Kit | undefined;
  readonly node: FlowNode;
  readonly el: string | undefined;
  readonly findings: readonly NotedFinding[];
  /** 그렸지만 보이지 않는 부품들. 화면을 그리지 않았으면 모른다. */
  readonly unseen: readonly string[] | undefined;
  readonly showExceptions: boolean;
  readonly onShowExceptions: (show: boolean) => void;
  readonly onOpen: (node: string) => void;
  readonly onPick: (el: string | undefined) => void;
}

export function AboutPanel(props: AboutPanelProps) {
  const { flow, kit, node, el, findings, onOpen, onPick } = props;
  const body = flow.bodies.get(node.id);
  const own = findingsAt(findings, node.id);
  const picked = elementOf(body, el);
  const needs = node.needs.map(roleName).join(', ');
  return (
    <div className="about">
      <header>
        <span className="graph-kind">
          <Icon name={kindIcons[node.kind]} />
          {kindName(node)}
          {node.frame !== undefined && ` · ${frames[node.frame]}`}
        </span>
        <h2>{node.name}</h2>
        <p>{node.purpose === '' ? '목적이 적혀 있지 않습니다.' : node.purpose}</p>
        {node.kind === 'STATE' && (
          <p className="quiet">
            주인 화면:{' '}
            <button type="button" className="link" onClick={() => onOpen(node.screen ?? '')}>
              {nodeName(flow, node.screen ?? '')}
            </button>
          </p>
        )}
        {needs !== '' && <p className="quiet">꼭 있어야 하는 부품: {needs}</p>}
      </header>

      {own.length > 0 && (
        <section className="strip findings">
          <h3>지적 {own.length}개</h3>
          <ul>
            {own.map((finding, index) => (
              <li key={index}>
                <FindingBadge kind={finding.kind} />{' '}
                {finding.at.length > 1 && <strong>{describePlace(finding, flow).split(' › ')[1]}: </strong>}
                {explain(finding, flow)}
              </li>
            ))}
          </ul>
        </section>
      )}

      {picked !== undefined && (
        <PickedElement flow={flow} node={node} kit={kit} element={picked} onClear={() => onPick(undefined)} />
      )}
      {body !== undefined && <Exceptions {...props} body={body} />}
      {body !== undefined && kit !== undefined && <Filtered flow={flow} kit={kit} body={body} />}

      {node.skips.length > 0 && (
        <section>
          <h3>건너뛴 검사 {node.skips.length}개</h3>
          <dl>
            {node.skips.map((skip) => (
              <div key={skip.rule}>
                <dt>{ruleName(skip.rule, flow)}</dt>
                <dd>{skip.reason === '' ? '이유가 적혀 있지 않습니다.' : `이유: ${skip.reason}`}</dd>
              </div>
            ))}
          </dl>
        </section>
      )}

      <Moves flow={flow} node={node} onOpen={onOpen} />
      {body !== undefined && <ElementList kit={kit} body={body} el={el} onPick={onPick} />}
    </div>
  );
}

/** 규칙이 통과시켰어도 사람이 다시 볼 자리다. 예외가 없을 때도 비율을 적어 숨기지 않았음을 알린다. */
function Exceptions({
  flow,
  kit,
  body,
  el,
  unseen,
  showExceptions,
  onShowExceptions,
  onPick,
}: AboutPanelProps & { readonly body: Body }) {
  const exceptions = exceptionsIn(body);
  const total = body.parts + body.pieces;
  return (
    <section>
      <h3>디자인 시스템을 쓴 정도</h3>
      <p>
        <strong>
          부품 {body.parts}, 직접 그린 것 {body.pieces}, 이미지 {imagesIn(body, kit).length}
        </strong>
        {total > 0 && body.pieces > 0 && ` (${Math.round((body.pieces / total) * 1000) / 10}%, 한도 10%)`}
      </p>
      <Unseen body={body} kit={kit} unseen={unseen} />
      {exceptions.length > 0 && (
        <>
          <label className="check">
            <input
              type="checkbox"
              checked={showExceptions}
              onChange={(event) => onShowExceptions(event.target.checked)}
            />
            직접 그린 요소를 화면에 표시
          </label>
          <ul className="exceptions">
            {exceptions.map((exception) => (
              <li key={exception.el}>
                <button
                  type="button"
                  className="link"
                  aria-pressed={exception.el === el}
                  onClick={() => onPick(exception.el === el ? undefined : exception.el)}
                >
                  {exception.el}
                </button>
                <p>{exception.reason === '' ? '직접 그린 이유가 적혀 있지 않습니다.' : exception.reason}</p>
                <p className="quiet">
                  {exception.tried.length === 0
                    ? '살펴본 부품이 적혀 있지 않습니다.'
                    : `살펴본 부품: ${exception.tried.map((part) => partOf(kit, part)?.name ?? part).join(', ')}`}
                </p>
              </li>
            ))}
          </ul>
        </>
      )}
      {flow.release === undefined && <p className="quiet">디자인 시스템 버전을 아직 정하지 않았습니다.</p>}
    </section>
  );
}

/** 부품 수에는 들어가지만 사람 눈에는 보이지 않는 부품. 많으면 예외 비율이 낮아 보인다. */
function Unseen({ body, kit, unseen }: Pick<AboutPanelProps, 'kit' | 'unseen'> & { readonly body: Body }) {
  if (unseen === undefined) {
    return <p className="quiet">보이지 않는 부품은 화면을 열어야 셀 수 있습니다.</p>;
  }
  if (unseen.length === 0) return null;
  const names = shownElements(body)
    .filter((element) => unseen.includes(element.el))
    .map((element) => elementName(element, kit));
  return (
    <p className="strip">
      <span>
        <strong>그려도 보이지 않는 부품 {unseen.length}개:</strong> {names.slice(0, 10).join(', ')}
        {names.length > 10 && ` 외 ${names.length - 10}개`}
      </span>
    </p>
  );
}

/** 시안에는 짧은 이름표만 붙는다. 무엇을 걸러냈는지는 디자인 시스템 화면에 있다. */
function Filtered({ flow, kit, body }: { readonly flow: Flow; readonly kit: Kit; readonly body: Body }) {
  const prepared = preparedKit(kit);
  const used = new Set(
    shownElements(body).flatMap((element) => (element.type === 'part' ? [element.part] : [])),
  );
  const filtered = [...used].flatMap((id) => {
    const part = prepared.part(id);
    return part === undefined || part.removed.length === 0 ? [] : [part];
  });
  if (filtered.length === 0) return null;
  const address = `/spaces/${encodeURIComponent(flow.space.slug)}/kit?version=${kit.version}`;
  return (
    <section>
      <h3>안전하지 않아 일부를 걸러낸 부품 {filtered.length}개</h3>
      <ul>
        {filtered.map(({ part, removed }) => (
          <li key={part.id}>
            <Link to={`${address}#part-${part.id}`}>{part.name}</Link>{' '}
            <span className="quiet">{removed.length}곳</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

function PickedElement({
  flow,
  node,
  kit,
  element,
  onClear,
}: {
  readonly flow: Flow;
  readonly node: FlowNode;
  readonly kit: Kit | undefined;
  readonly element: FlowElement;
  readonly onClear: () => void;
}) {
  const moves = transitionsOf(flow, node, element);
  return (
    <section className="picked">
      <h3>고른 요소</h3>
      <p>
        <strong>{elementName(element, kit)}</strong> <code>{element.el}</code>
      </p>
      {element.type === 'part' && element.state !== 'DEFAULT' && <p>상태: {stateNames[element.state]}</p>}
      {element.type === 'part' && element.repeat && (
        <p>
          <Icon name="repeat" /> 자료 수만큼 반복됩니다. 시안에는 한 번만 그립니다.
        </p>
      )}
      {moves.length > 0 && (
        <p>
          누르면: {moves.map((move) => `${transitionLabel(move)} → ${nodeName(flow, move.to)}`).join(', ')}
        </p>
      )}
      {element.type === 'part' && element.stay !== undefined && (
        <p>눌러도 이동하지 않는 이유: {element.stay}</p>
      )}
      <button type="button" onClick={onClear}>
        고르기 취소
      </button>
    </section>
  );
}

function Moves({
  flow,
  node,
  onOpen,
}: {
  readonly flow: Flow;
  readonly node: FlowNode;
  readonly onOpen: (node: string) => void;
}) {
  const arrivals = incoming(flow, node.id);
  return (
    <>
      <section>
        <h3>나가는 이동 {node.go.length}개</h3>
        {node.go.length === 0 ? (
          <p className="quiet">없음</p>
        ) : (
          <ul className="moves">
            {node.go.map((transition) => (
              <Move
                key={transition.id}
                direction="out"
                transition={transition}
                other={transition.to}
                flow={flow}
                onOpen={onOpen}
              />
            ))}
          </ul>
        )}
      </section>
      <section>
        <h3>들어오는 이동 {arrivals.length}개</h3>
        {arrivals.length === 0 ? (
          <p className="quiet">없음</p>
        ) : (
          <ul className="moves">
            {arrivals.map(({ from, transition }) => (
              <Move
                key={`${from.id}/${transition.id}`}
                direction="in"
                transition={transition}
                other={from.id}
                flow={flow}
                onOpen={onOpen}
              />
            ))}
          </ul>
        )}
      </section>
    </>
  );
}

function Move({
  direction,
  transition,
  other,
  flow,
  onOpen,
}: {
  readonly direction: 'in' | 'out';
  readonly transition: Transition;
  readonly other: string;
  readonly flow: Flow;
  readonly onOpen: (node: string) => void;
}) {
  const details = [
    triggers[transition.by],
    transition.on === 'NEXT' ? undefined : outcomes[transition.on],
    transition.open === 'PAGE' ? undefined : openings[transition.open],
    transition.condition,
  ].filter((detail) => detail !== undefined);
  return (
    <li>
      <Icon name={triggerIcons[transition.by]} />
      <span>
        {direction === 'out' && <>{transitionLabel(transition)} → </>}
        {nodeOf(flow, other) === undefined ? (
          <strong className="lost">{other} (그래프에 없음)</strong>
        ) : (
          <button type="button" className="link" onClick={() => onOpen(other)}>
            {nodeName(flow, other)}
          </button>
        )}
        {direction === 'in' && <> → {transitionLabel(transition)}</>}
        <small className="quiet">{details.join(' · ')}</small>
      </span>
    </li>
  );
}

/** 키보드와 낭독기로 요소를 고르는 길이기도 하다. */
function ElementList({
  kit,
  body,
  el,
  onPick,
}: {
  readonly kit: Kit | undefined;
  readonly body: Body;
  readonly el: string | undefined;
  readonly onPick: (el: string | undefined) => void;
}) {
  const elements = shownElements(body);
  const shown = elements.slice(0, 200);
  return (
    <details className="elements">
      <summary>화면의 요소 {elements.length}개</summary>
      <ul>
        {shown.map((element) => (
          <li key={element.el}>
            <button
              type="button"
              className="link"
              aria-pressed={element.el === el}
              onClick={() => onPick(element.el === el ? undefined : element.el)}
            >
              {elementName(element, kit)}
            </button>
          </li>
        ))}
      </ul>
      {shown.length < elements.length && (
        <p className="quiet">처음 {shown.length}개만 보입니다. 나머지는 화면에서 직접 고르세요.</p>
      )}
    </details>
  );
}
