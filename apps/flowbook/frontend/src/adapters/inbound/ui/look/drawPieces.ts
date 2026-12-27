import type { Piece } from '../../../../domain/flow/flow';
import type { Drawing } from '../../../../domain/look/piece';
import { readPiece } from '../../../../domain/look/piece';

const SVG = 'http://www.w3.org/2000/svg';
const STROKE = 1.5;

/** 디자인 시스템 없이 직접 그린 조각. 색은 모두 `currentColor`다. */
export function drawPieces(
  pieces: readonly Piece[],
  assetUrl: (asset: string) => string,
): readonly Element[] {
  return pieces.map((piece) => drawPiece(readPiece(piece), assetUrl));
}

function drawPiece(drawing: Drawing, assetUrl: (asset: string) => string): Element {
  switch (drawing.kind) {
    case 'text':
      return span('text', drawing.text);
    case 'unreadable':
      return span('unreadable', `그릴 수 없는 조각: ${drawing.text}`);
    case 'image': {
      const image = document.createElement('img');
      image.src = assetUrl(drawing.asset);
      image.alt = '직접 넣은 이미지';
      return image;
    }
    case 'path': {
      const svg = canvas(drawing.box ?? 0, drawing.box ?? 0);
      svg.append(shape('path', { d: drawing.d }));
      if (drawing.box === undefined) svg.dataset.measure = '';
      return svg;
    }
    case 'shape':
      return drawShape(drawing);
  }
}

function drawShape(drawing: Extract<Drawing, { kind: 'shape' }>): Element {
  const { width, radius } = drawing;
  const height = drawing.shape === 'line' ? STROKE * 2 : drawing.height;
  const svg = canvas(width, height);
  const inset = STROKE / 2;
  if (drawing.shape === 'line') {
    svg.append(shape('path', { d: `M0 ${STROKE}H${width}` }));
  } else if (drawing.shape === 'rect') {
    const size = { width: Math.max(0, width - STROKE), height: Math.max(0, height - STROKE) };
    svg.append(shape('rect', { x: inset, y: inset, ...size, rx: radius }));
  } else {
    const radii = { rx: Math.max(0, width / 2 - inset), ry: Math.max(0, height / 2 - inset) };
    svg.append(shape('ellipse', { cx: width / 2, cy: height / 2, ...radii }));
  }
  return svg;
}

function canvas(width: number, height: number): SVGSVGElement {
  const svg = document.createElementNS(SVG, 'svg');
  svg.setAttribute('viewBox', `0 0 ${width} ${height}`);
  svg.setAttribute('width', String(width));
  svg.setAttribute('height', String(height));
  svg.setAttribute('aria-hidden', 'true');
  return svg;
}

function shape(name: string, attributes: Readonly<Record<string, string | number>>): SVGElement {
  const element = document.createElementNS(SVG, name);
  for (const [attribute, value] of Object.entries(attributes)) element.setAttribute(attribute, String(value));
  return element;
}

function span(className: string, text: string): HTMLElement {
  const element = document.createElement('span');
  element.className = className;
  element.textContent = text;
  return element;
}

/** 벡터의 자리를 그린 크기에 맞춘다. 재기와 고치기를 나눠 배치 계산이 한 번만 일어나게 한다. */
export function measurePaths(hosts: readonly HTMLElement[]): void {
  hosts
    .flatMap((host) => [...(host.shadowRoot?.querySelectorAll<SVGSVGElement>('svg[data-measure]') ?? [])])
    .map((svg) => ({ svg, box: svg.getBBox() }))
    .forEach(({ svg, box }) => {
      const width = Math.ceil(box.width + STROKE * 2);
      const height = Math.ceil(box.height + STROKE * 2);
      svg.setAttribute('viewBox', `${box.x - STROKE} ${box.y - STROKE} ${width} ${height}`);
      svg.setAttribute('width', String(width));
      svg.setAttribute('height', String(height));
    });
}
