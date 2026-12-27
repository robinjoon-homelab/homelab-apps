import type { CSSProperties, RefObject } from 'react';
import { useEffect, useMemo, useRef, useState } from 'react';
import type { Flow, FlowElement, FlowNode, Transition } from '../../../../domain/flow/flow';
import { drawable, frameOf, frameSizes, nodeOf } from '../../../../domain/flow/flow';
import { transitionsOf, unpressedTransitions } from '../../../../domain/flow/describe';
import { frames, kindName, nodeName } from '../../../../domain/flow/words';
import type { Layer, Place } from '../../../../domain/flow/walk';
import { useBackend } from '../common/BackendContext';
import { Icon } from '../common/Icon';
import type { Theme } from '../common/theme';
import { useTheme } from '../common/theme';
import type { DrawReport } from '../look/drawBody';
import type { Mark } from '../look/marks';
import { BodySurface } from '../look/BodySurface';
import type { PreparedKit } from '../look/preparedKit';
import { Branches, BranchList } from './Branches';
import { kindIcons } from './GraphNode';
import type { FlowPlace } from './useFlowPlace';

export interface ScreenViewProps {
  readonly flow: Flow;
  readonly kit: PreparedKit;
  readonly at: FlowPlace;
  readonly picking: boolean;
  readonly onPicking: (picking: boolean) => void;
  readonly marks: ReadonlyMap<string, readonly Mark[]>;
  readonly onPick: (el: string) => void;
  /** 지금 노드를 그린 결과. 아직 그리지 않았으면 없다. */
  readonly report: DrawReport | undefined;
  readonly onDrawn: (node: string, report: DrawReport) => void;
}

export function ScreenView(props: ScreenViewProps) {
  const { flow, kit, at, picking, onPicking, marks, onPick, report, onDrawn } = props;
  const { place, trail } = at;
  const node = nodeOf(flow, place.at);
  const theme = useTheme();
  const stage = useStageFocus(`${trail.length} ${place.at}`);
  const [actualSize, setActualSize] = useState(false);
  const [asked, setAsked] = useState<{ readonly from: Place; readonly options: readonly Transition[] }>();
  // 다른 자리로 갔거나 같은 자리로 다시 왔으면 지난 물음은 끝난 것이다.
  if (asked !== undefined && asked.from !== place) setAsked(undefined);
  if (node === undefined)
    return <p className="message quiet">그래프에 노드가 생기면 여기에 화면이 보입니다.</p>;

  const press = (element: FlowElement) => {
    const options = transitionsOf(flow, node, element);
    const [only] = options;
    if (options.length === 1 && only !== undefined) at.go(only);
    else setAsked({ from: place, options });
  };
  const open = drawable(node);

  return (
    <section className="screen" aria-label="화면">
      <div className="screen-tools">
        <button
          type="button"
          className="plain"
          disabled={trail.length < 2}
          onClick={() => at.backTo(trail.length - 2)}
        >
          <Icon name="back" />
          뒤로
        </button>
        <Trail flow={flow} trail={trail} onBack={at.backTo} />
        <span className="tool-group">
          <button
            type="button"
            className="plain"
            aria-pressed={actualSize}
            onClick={() => setActualSize(!actualSize)}
          >
            실제 크기
          </button>
          {flow.version === flow.latest && (
            <button
              type="button"
              className="plain"
              aria-pressed={picking}
              onClick={() => onPicking(!picking)}
            >
              <Icon name="comment" />
              요소 고르기
            </button>
          )}
        </span>
      </div>
      {picking && (
        <p className="strip" role="status">
          댓글을 달 요소를 누르세요. 고르는 동안에는 시안의 버튼이 움직이지 않습니다.
        </p>
      )}
      <Stage
        pane={stage}
        flow={flow}
        kit={kit}
        place={place}
        node={node}
        theme={theme}
        actualSize={actualSize}
        picking={picking}
        marks={marks}
        onPress={press}
        onPick={(element) => onPick(element.el)}
        onDrawn={onDrawn}
      />
      {!open && <Branches key={place.at} flow={flow} node={node} onGo={at.go} />}
      {asked !== undefined && (
        <div className="branches" role="group" aria-label="이 요소가 일으키는 이동">
          <h3>어느 이동을 따라갈까요?</h3>
          <BranchList flow={flow} transitions={asked.options} onGo={at.go} />
        </div>
      )}
      {open && <Unpressed flow={flow} node={node} unreachable={report?.unreachable ?? []} onGo={at.go} />}
    </section>
  );
}

export const STAGE_ID = 'stage';

/**
 * 시안의 버튼을 누르면 그 버튼이 화면에서 사라져 초점이 갈 곳을 잃는다. 그때만 새 화면으로 초점을 옮긴다.
 * 낭독기는 새 화면의 이름을 읽고, 다음 Tab은 새 화면의 첫 버튼으로 간다.
 */
function useStageFocus(visit: string): RefObject<HTMLDivElement | null> {
  const stage = useRef<HTMLDivElement>(null);
  const seen = useRef(visit);
  useEffect(() => {
    if (seen.current === visit) return;
    seen.current = visit;
    if (document.activeElement === null || document.activeElement === document.body) {
      stage.current?.focus({ preventScroll: true });
    }
  }, [visit]);
  return stage;
}

function Trail({
  flow,
  trail,
  onBack,
}: {
  readonly flow: Flow;
  readonly trail: readonly Place[];
  readonly onBack: (index: number) => void;
}) {
  const shown = trail.map((place, index) => ({ place, index })).slice(-4);
  return (
    <ol className="trail" aria-label="지나온 길">
      {shown.length < trail.length && <li aria-hidden="true">…</li>}
      {shown.map(({ place, index }) =>
        index === trail.length - 1 ? (
          <li key={index} aria-current="step">
            {nodeName(flow, place.at)}
          </li>
        ) : (
          <li key={index}>
            <button type="button" className="link" onClick={() => onBack(index)}>
              {nodeName(flow, place.at)}
            </button>
          </li>
        ),
      )}
    </ol>
  );
}

interface StageProps {
  readonly pane: RefObject<HTMLDivElement | null>;
  readonly flow: Flow;
  readonly kit: PreparedKit;
  readonly place: Place;
  readonly node: FlowNode;
  readonly theme: Theme;
  readonly actualSize: boolean;
  readonly picking: boolean;
  readonly marks: ReadonlyMap<string, readonly Mark[]>;
  readonly onPress: (element: FlowElement) => void;
  readonly onPick: (element: FlowElement) => void;
  readonly onDrawn: (node: string, report: DrawReport) => void;
}

const noMarks: ReadonlyMap<string, readonly Mark[]> = new Map();

/** 화면 크기의 틀에 겹친 화면을 아래부터 그린다. 틀보다 자리가 좁으면 줄여서 다 보이게 한다. */
function Stage(props: StageProps) {
  const { pane, flow, place, node, actualSize } = props;
  const name = `${kindName(node)}, ${node.name}`;
  const [room, setRoom] = useState({ width: 0, height: 0 });
  const [below] = place.layers;
  const bottom = nodeOf(flow, below?.node);

  useEffect(() => {
    const element = pane.current;
    if (element === null) return;
    const observer = new ResizeObserver(() =>
      setRoom({ width: element.clientWidth, height: element.clientHeight }),
    );
    observer.observe(element);
    return () => observer.disconnect();
  }, [pane]);

  if (bottom === undefined) {
    return (
      <div className="stage" id={STAGE_ID} ref={pane} role="group" aria-label={name} tabIndex={-1}>
        <NodeCard node={node} />
      </div>
    );
  }
  const frame = frameOf(flow, bottom);
  const { width, height } = frameSizes[frame];
  const fitting = Math.min(1, (room.width - 32) / width, (room.height - 48) / height);
  const scale = actualSize ? 1 : Math.max(0.1, room.width === 0 ? 0.5 : fitting);
  const waiting = !drawable(node);
  return (
    <div className="stage" id={STAGE_ID} ref={pane} role="group" aria-label={name} tabIndex={-1}>
      <p className="stage-size quiet">
        {frames[frame]} {width}×{height}
        {scale < 1 && ` · ${Math.round(scale * 100)}%`}
      </p>
      <div className="device-room" style={{ width: width * scale, height: height * scale }}>
        <div
          className="device"
          style={
            {
              width,
              height,
              transform: `scale(${scale})`,
              colorScheme: props.theme,
              // 시안을 줄여도 표시의 이름표는 읽을 크기로 남긴다.
              '--inverse': 1 / scale,
            } as CSSProperties
          }
        >
          {place.layers.map((layer, index) => (
            <StageLayer
              key={`${index}/${layer.node}`}
              {...props}
              layer={layer}
              active={index === place.layers.length - 1 && !waiting}
            />
          ))}
          {waiting && <div className="device-dim" />}
        </div>
      </div>
      {waiting && <NodeCard node={node} />}
    </div>
  );
}

function StageLayer({
  flow,
  kit,
  theme,
  layer,
  active,
  picking,
  marks,
  onPress,
  onPick,
  onDrawn,
}: StageProps & { readonly layer: Layer; readonly active: boolean }) {
  const backend = useBackend();
  const node = nodeOf(flow, layer.node);
  const body = flow.bodies.get(layer.node);
  const leads = useMemo(
    () => (element: FlowElement) =>
      active && node !== undefined && transitionsOf(flow, node, element).length > 0,
    [flow, node, active],
  );
  if (node === undefined) return null;
  return (
    <div className="device-layer" data-opening={layer.opening} inert={!active}>
      <div className="device-sheet">
        {body === undefined ? (
          <div className="message">
            <h3>{node.name}</h3>
            <p>아직 그리지 않은 화면입니다.</p>
          </div>
        ) : (
          <BodySurface
            body={body}
            kit={kit}
            theme={theme}
            label={`${node.name} 시안`}
            marks={active ? marks : noMarks}
            assetUrl={backend.assetUrl}
            leads={leads}
            mode={picking && active ? 'pick' : 'follow'}
            onPress={onPress}
            onPick={onPick}
            onDrawn={active ? (report) => onDrawn(layer.node, report) : undefined}
          />
        )}
      </div>
    </div>
  );
}

function NodeCard({ node }: { readonly node: FlowNode }) {
  return (
    <div className="node-card" data-kind={node.kind}>
      <span className="graph-kind">
        <Icon name={kindIcons[node.kind]} />
        {kindName(node)}
      </span>
      <strong>{node.name}</strong>
      {node.purpose !== '' && <p>{node.purpose}</p>}
    </div>
  );
}

/** 시안의 요소를 눌러서는 갈 수 없는 이동을 따로 보여 준다. */
function Unpressed({
  flow,
  node,
  unreachable,
  onGo,
}: {
  readonly flow: Flow;
  readonly node: FlowNode;
  readonly unreachable: readonly string[];
  readonly onGo: (transition: Transition) => void;
}) {
  const transitions = unpressedTransitions(flow, node, flow.bodies.get(node.id), unreachable);
  if (transitions.length === 0) return null;
  const automatic = transitions.every((transition) => transition.by !== 'USER');
  return (
    <div className="branches" role="group" aria-label="화면에서 누를 수 없는 이동">
      <h3>{automatic ? '저절로 일어나는 이동' : '화면에서 누를 수 없는 이동'}</h3>
      <BranchList flow={flow} transitions={transitions} onGo={onGo} />
    </div>
  );
}
