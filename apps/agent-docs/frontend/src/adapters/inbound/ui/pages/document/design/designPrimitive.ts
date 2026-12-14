import type { CSSProperties } from 'react';
import type { DesignJson, DesignObject } from '../../../../../../domain/document/designBlock';
import { asNumber, asObject, asText } from '../../../../../../domain/flow/designValue';
import { designThemeColor } from '../../../../../../domain/flow/designTheme';
import { geometryViewport } from './DesignGeometryPaths';
import type { primitiveRuntime } from './designSystemCatalog';

type Runtime = ReturnType<typeof primitiveRuntime>;

function axis(value?: DesignJson): DesignObject | undefined {
  const size = asObject(value);
  const mode = size.mode;
  if (mode === 'fill' || mode === 'hug') return { mode };
  if (mode !== 'fixed' && mode !== 'percent') return;
  const n = asNumber(mode === 'fixed' ? size.px : size.percent);
  if (n !== undefined && n >= 0) return { mode, value: n };
}

// Keep React's interactive layer and SVG. The supplier's inert host normalizes the primitive and both axes.
export function primitiveAttributes(runtime: Runtime, node: DesignObject, style: CSSProperties) {
  const kind = asText(node.kind);
  if (!runtime || !kind || kind === 'unresolved') return;
  const size = asObject(node.size);
  const width = axis(size.x);
  const height = axis(size.y);
  const shape = asText(asObject(node.geometry).kind);
  const layout = asText(asObject(node.layout).mode);
  const host = runtime.createPrimitiveLayer(kind, {
    ...(width && { width }),
    ...(height && { height }),
    ...(kind === 'shape' && shape && { shape }),
    ...(kind === 'group' && (layout === 'row' || layout === 'column') && { layout }),
  });
  for (const dim of ['width', 'height'] as const) {
    const key = '--hl-primitive-' + dim;
    const length = host.style.getPropertyValue(key);
    Object.assign(style, { [key]: length || 'auto' });
    if (host.dataset[dim] === 'hug' && kind !== 'shape' && kind !== 'vector' && kind !== 'boolean')
      style[dim] ??= 'fit-content';
  }
  if (width || height) {
    style.flexShrink ??= 0;
    style.minWidth ??= 0;
    style.minHeight ??= 0;
  }
  return {
    'data-kind': host.dataset.kind,
    'data-shape': host.dataset.shape,
    'data-width': host.dataset.width,
    'data-height': host.dataset.height,
    'data-layout': layout ?? host.dataset.layout,
  };
}

export function primitiveStyle(node: DesignObject, tokens: DesignObject, mode?: string): CSSProperties {
  const source = asObject(node.style);
  const style: CSSProperties = {};
  if ((node.kind === 'box' || node.kind === 'image') && !node.library) {
    if (source.fill === undefined && source.fills === undefined && source.backgroundPattern === undefined)
      style.backgroundColor = designThemeColor(tokens, 'surface', mode);
    if (source.radius === undefined) style.borderRadius = asNumber(asObject(tokens.radius).group);
  }
  if (node.kind === 'group' && asObject(node.layout).gap === undefined) {
    const spacing = tokens.space;
    style.display = 'flex';
    style.flexDirection = 'column';
    style.alignItems = 'start';
    if (Array.isArray(spacing) && spacing.includes(12)) style.gap = 12;
  }
  if (node.kind === 'text' || node.kind === 'icon') style.color = designThemeColor(tokens, 'ink', mode);
  return style;
}

export function paintedShape(node: DesignObject, tokens?: DesignObject, mode?: string): DesignObject {
  if (!tokens) return node;
  if (node.kind === 'shape' && !node.viewBox && node.size) {
    const bounds = geometryViewport(node);
    if (bounds && bounds.width > 0 && bounds.height > 0)
      node = { ...node, viewBox: { ...bounds, fit: 'stretch' } };
  }
  const geometry = asObject(node.geometry);
  if (
    node.kind === 'shape' &&
    geometry.kind === 'rect' &&
    geometry.corners === undefined &&
    !asObject(node.style).radius
  ) {
    const r = asNumber(asObject(tokens.radius).control);
    if (r !== undefined) {
      const radius = { x: r, y: r };
      node = {
        ...node,
        geometry: {
          ...geometry,
          corners: { topLeft: radius, topRight: radius, bottomLeft: radius, bottomRight: radius },
        },
      };
    }
  }
  const style = asObject(node.style);
  if (style.fills !== undefined || style.strokes !== undefined) return node;
  const open = geometry.kind === 'line' || (geometry.kind === 'arc' && geometry.closure === 'open');
  // Open shapes have no face. The inspector's single paint applies to their stroke.
  if (style.fill !== undefined && (!open || typeof style.fill !== 'string')) return node;
  const color =
    asText(style.fill) ?? designThemeColor(tokens, node.kind === 'shape' ? 'action' : 'ink', mode);
  if (!color) return node;
  const paint: DesignObject = open
    ? { fills: [], strokes: [{ width: 2, paint: { kind: 'solid', color } }] }
    : { fill: color };
  return { ...node, style: { ...style, ...paint } };
}
