import { useEffect, useLayoutEffect, useRef } from 'react';
import type { Body, FlowElement } from '../../../../domain/flow/flow';
import type { Theme } from '../common/theme';
import type { Drawn } from './drawBody';
import { drawBody, finishDrawing, paintMarks } from './drawBody';
import type { PreparedKit } from './preparedKit';
import { surfaceSheet } from './sheets';

export type Mark = 'picked' | 'exception' | 'commented';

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
}

const nothingDrawn: Drawn = { roots: [], elements: new Map(), hosts: new Map() };

/** 본문 하나를 Shadow DOM 안에 그린다. 요소가 천 개일 수 있어 React 노드로 만들지 않는다. */
export function BodySurface(props: BodySurfaceProps) {
  const { body, kit, theme, label, marks, assetUrl, leads, mode } = props;
  const frame = useRef<HTMLDivElement>(null);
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
    finishDrawing(next);
    drawn.current = next;
  }, [body, kit, assetUrl, leads]);

  useLayoutEffect(() => {
    paintMarks(drawn.current, marks);
  }, [marks, body, kit, assetUrl, leads]);

  useEffect(() => {
    const host = frame.current;
    if (host === null) return;
    const pressed = (event: Event) => {
      const { mode: current, onPick, onPress, leads: goes } = latest.current;
      const path = event.composedPath().map((target) => drawn.current.elements.get(target as HTMLElement));
      const target = path.find((element) => element !== undefined && (current === 'pick' || goes(element)));
      if (target === undefined) return;
      // 이름표를 누르면 브라우저가 입력칸에도 클릭을 한 번 더 보낸다. 기본 동작을 막아 두 번 이동하지 않게 한다.
      event.preventDefault();
      if (current === 'pick') onPick(target);
      else onPress(target);
    };
    const keyed = (event: KeyboardEvent) => {
      const target = event.composedPath()[0];
      if (event.key !== 'Enter' && event.key !== ' ') return;
      if (!(target instanceof HTMLElement) || target.matches('button, input, select, textarea')) return;
      event.preventDefault();
      target.click();
    };
    host.addEventListener('click', pressed);
    host.addEventListener('keydown', keyed);
    return () => {
      host.removeEventListener('click', pressed);
      host.removeEventListener('keydown', keyed);
    };
  }, []);

  return (
    <div
      ref={frame}
      className="body-surface"
      role="group"
      aria-label={label}
      data-picking={mode === 'pick' ? '' : undefined}
      style={{ colorScheme: theme }}
    />
  );
}
