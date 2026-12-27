import { useEffect, useLayoutEffect, useRef } from 'react';
import type { Body, FlowElement } from '../../../../domain/flow/flow';
import type { Theme } from '../common/theme';
import type { Drawn, DrawReport } from './drawBody';
import { drawBody, finishDrawing } from './drawBody';
import type { Mark, Marked } from './marks';
import { followMarks } from './marks';
import type { PreparedKit } from './preparedKit';
import { surfaceSheet } from './sheets';

export interface BodySurfaceProps {
  readonly body: Body;
  readonly kit: PreparedKit;
  readonly theme: Theme;
  readonly label: string;
  readonly marks: ReadonlyMap<string, readonly Mark[]>;
  readonly assetUrl: (asset: string) => string;
  readonly leads: (element: FlowElement) => boolean;
  /** `follow`는 시안의 버튼을 누르고, `pick`은 댓글을 달 요소를 고른다. */
  readonly mode: 'follow' | 'pick';
  readonly onPress: (element: FlowElement) => void;
  readonly onPick: (element: FlowElement) => void;
  /** 그린 뒤에야 알 수 있는 것을 알린다. */
  readonly onDrawn?: (report: DrawReport) => void;
}

const nothingDrawn: Drawn = {
  roots: [],
  elements: new Map(),
  hosts: new Map(),
  filtered: new Set(),
  controls: new Map(),
  counted: new Map(),
};

/** 본문 하나를 Shadow DOM 안에 그린다. 요소가 천 개일 수 있어 React 노드로 만들지 않는다. */
export function BodySurface(props: BodySurfaceProps) {
  const { body, kit, theme, label, marks, assetUrl, leads, mode } = props;
  const frame = useRef<HTMLDivElement>(null);
  const layer = useRef<HTMLDivElement>(null);
  const drawn = useRef<Drawn>(nothingDrawn);
  const latest = useRef(props);

  useEffect(() => {
    latest.current = props;
  });

  useLayoutEffect(() => {
    const host = frame.current;
    if (host === null) return;
    const surface = host.shadowRoot ?? host.attachShadow({ mode: 'open' });
    surface.adoptedStyleSheets = [surfaceSheet(), kit.tokenSheet];
    const next = drawBody(body.elements, { kit, assetUrl, leads });
    surface.replaceChildren(...next.roots);
    drawn.current = next;
    latest.current.onDrawn?.(finishDrawing(next, host));
  }, [body, kit, assetUrl, leads]);

  useLayoutEffect(() => {
    if (frame.current === null || layer.current === null) return;
    return showMarks(frame.current, layer.current, drawn.current, marks, mode === 'pick');
  }, [marks, mode, body, kit, assetUrl, leads]);

  useEffect(() => {
    const host = frame.current;
    if (host === null) return;
    const elementsIn = (event: Event) =>
      event
        .composedPath()
        .map((target) => drawn.current.elements.get(target as HTMLElement))
        .filter((element) => element !== undefined);
    const press = (event: Event, element: FlowElement) => {
      // 이름표를 누르면 브라우저가 입력칸에도 클릭을 한 번 더 보낸다. 기본 동작을 막아 두 번 이동하지 않게 한다.
      event.preventDefault();
      if (latest.current.mode === 'pick') latest.current.onPick(element);
      else latest.current.onPress(element);
    };
    const pressed = (event: Event) => {
      const { mode: current, leads: goes } = latest.current;
      const element = elementsIn(event).find((candidate) => current === 'pick' || goes(candidate));
      if (element !== undefined) press(event, element);
    };
    const keyed = (event: KeyboardEvent) => {
      if ((event.key !== 'Enter' && event.key !== ' ') || event.isComposing) return;
      const target = event.composedPath()[0];
      const [nearest] = elementsIn(event);
      if (!(target instanceof HTMLElement) || nearest === undefined) return;
      // 버튼은 브라우저가 클릭으로 바꿔 준다. 입력칸의 스페이스는 글자이거나 값을 켜고 끄는 일이다.
      if (target.matches('button, textarea') || (target.matches('input, select') && event.key === ' '))
        return;
      if (latest.current.mode === 'pick' || latest.current.leads(nearest)) press(event, nearest);
    };
    host.addEventListener('click', pressed);
    host.addEventListener('keydown', keyed);
    return () => {
      host.removeEventListener('click', pressed);
      host.removeEventListener('keydown', keyed);
    };
  }, []);

  return (
    <div className="body-room">
      <div
        ref={frame}
        className="body-surface"
        role="group"
        aria-label={label}
        data-picking={mode === 'pick' ? '' : undefined}
        style={{ colorScheme: theme }}
      />
      <div ref={layer} className="body-marks" aria-hidden="true" />
    </div>
  );
}

/** 요소를 따라다니는 표시를 켠다. 고르는 동안에는 가리킨 요소도 표시한다. */
function showMarks(
  surface: HTMLElement,
  layer: HTMLElement,
  drawn: Drawn,
  marks: ReadonlyMap<string, readonly Mark[]>,
  picking: boolean,
): () => void {
  const marked: Marked[] = [];
  for (const [el, host] of drawn.hosts) {
    if (drawn.filtered.has(el)) marked.push({ host, el, mark: 'filtered' });
    for (const mark of marks.get(el) ?? []) marked.push({ host, el, mark });
  }
  if (marked.length === 0 && !picking) {
    layer.replaceChildren();
    return () => undefined;
  }
  let shown: readonly Marked[] = marked;
  const pointed = (event: Event) => {
    const host = event.composedPath().find((target) => drawn.elements.has(target as HTMLElement));
    const element = drawn.elements.get(host as HTMLElement);
    shown =
      element === undefined
        ? marked
        : [...marked, { host: host as HTMLElement, el: element.el, mark: 'aim' }];
  };
  const stop = followMarks(layer, surface, () => shown);
  if (!picking) return stop;
  surface.addEventListener('pointerover', pointed);
  surface.addEventListener('pointerleave', pointed);
  return () => {
    stop();
    surface.removeEventListener('pointerover', pointed);
    surface.removeEventListener('pointerleave', pointed);
  };
}
