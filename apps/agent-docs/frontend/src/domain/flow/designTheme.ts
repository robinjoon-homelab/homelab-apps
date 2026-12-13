import { equalDesignValues, type DesignJson, type DesignObject } from '../document/designBlock';
import { asNumber, asObject, asObjects, asText, isDesignObject } from './designValue';
import templates from './wireComponentTemplates.json';

export type DesignTheme = { tokens: DesignObject; originals: readonly DesignObject[] };

export function isDarkDesignMode(mode?: string) {
  return mode === 'dark' || mode === 'hl-dark';
}

export function designThemeColor(tokens: DesignObject | undefined, name: string, mode?: string) {
  const pair = asObject(tokens?.color)[name];
  return Array.isArray(pair) ? asText(pair[isDarkDesignMode(mode) ? 1 : 0] as DesignJson) : undefined;
}

const originals = new Map<string, DesignObject>(
  Object.values(templates).map((t) => [t.id, t as DesignObject]),
);
const wireColors: Record<string, string> = {
  '#1f1f1d': 'ink',
  '#5f5e5a': 'muted',
  '#6b6a65': 'muted',
  '#ffffff': 'paper',
  '#cfcdc7': 'edge',
  '#9a9893': 'edge',
  '#e3e2de': 'line',
  '#efefec': 'surface',
  '#f7f7f5': 'surface',
  '#e7e7e3': 'surface',
  '#2a5bd7': 'action',
  '#eef3fe': 'wash',
  '#cddcfb': 'action',
  '#1f3f8f': 'action',
  '#fdece8': 'danger-bg',
  '#f5c9bf': 'danger',
  '#a42d18': 'danger',
  '#e3f5e8': 'ok-bg',
  '#bfe5cb': 'ok',
  '#1d7a3d': 'ok',
  '#1414126b': 'ink',
};

function wireRole(component: string, key: string, color: string) {
  if (component === 'wire:button' && key === 'fill' && color === '#1f1f1d') return 'action';
  if (component === 'wire:button' && key === 'color' && color === '#ffffff') return 'on-action';
  if (key === 'color' && color === '#efefec') return 'line';
  return wireColors[color];
}

function wireRadius(component: string, radius: DesignObject, tokens: DesignObject) {
  const corners = Object.values(radius);
  const grayBox = component === 'wire:box' && radius.topLeft === 6;
  const group = !grayBox && ['wire:box', 'wire:list', 'wire:option', 'wire:image'].includes(component);
  const value = asNumber(asObject(tokens.radius)[group ? 'group' : 'control']);
  if (value === undefined || !corners.every((n) => n === 6 || n === 8 || n === 10)) return radius;
  return Object.fromEntries(Object.keys(radius).map((key) => [key, value]));
}

function matchesColor(token: DesignObject, role: string, original: DesignObject) {
  if (token.value !== designThemeColor(original, role)) return false;
  return asObjects(token.modes).every(
    ({ mode, value }) =>
      typeof mode === 'string' &&
      ['dark', 'hl-dark', 'light', 'hl-light'].includes(mode) &&
      value === designThemeColor(original, role, mode),
  );
}

export class SceneTheme {
  // Generated references are private to the template, so they cannot shadow a document token.
  private readonly bindings = new Map<DesignObject, DesignObject>();
  constructor(private readonly theme: DesignTheme) {}

  private colorToken(role: string, alpha = '') {
    const light = designThemeColor(this.theme.tokens, role);
    const dark = designThemeColor(this.theme.tokens, role, 'dark');
    if (!light || !dark) return;
    return {
      value: light + alpha,
      modes: ['dark', 'hl-dark'].map((mode) => ({ mode, value: dark + alpha })),
    };
  }

  token(entry: DesignObject) {
    if (entry.type !== 'color' || typeof entry.id !== 'string' || !entry.id.startsWith('hl-')) return entry;
    const role = entry.id.slice(3);
    if (!this.theme.originals.some((original) => matchesColor(entry, role, original))) return entry;
    return { ...entry, ...this.colorToken(role) };
  }

  wireToken(reference: DesignObject) {
    return this.bindings.get(reference);
  }

  component(definition: DesignObject) {
    const id = asText(definition.id);
    const original = id && originals.get(id);
    if (!id || !original || !equalDesignValues(definition, original)) return definition;
    return asObject(this.bind(id, definition));
  }

  private bind(component: string, value: DesignJson, key = ''): DesignJson {
    if (Array.isArray(value)) return (value as readonly DesignJson[]).map((v) => this.bind(component, v));
    if (isDesignObject(value)) {
      if (key === 'radius') return wireRadius(component, value, this.theme.tokens);
      return Object.fromEntries(Object.entries(value).map(([k, v]) => [k, this.bind(component, v, k)]));
    }
    if ((key !== 'color' && key !== 'fill') || typeof value !== 'string') return value;
    const role = wireRole(component, key, value);
    const token = role && this.colorToken(role, value.slice(7));
    if (!token) return value;
    const reference = { token: role };
    this.bindings.set(reference, token);
    return reference;
  }
}
