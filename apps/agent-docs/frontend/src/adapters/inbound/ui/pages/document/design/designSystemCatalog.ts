import type {
  DesignJson,
  DesignObject,
  FlowDesignBlock,
} from '../../../../../../domain/document/designBlock';
import { designTheme, editDesignTheme } from '../../../../../../domain/flow/editDesignTheme';
import { asObject, asText, isDesignObject } from '../../../../../../domain/flow/designValue';

export type DesignSystemProp =
  | { label: string; type: 'string' | 'boolean' }
  | { label: string; type: 'enum'; options: readonly { label: string; value: string }[] };
export type DesignSystemComponent = {
  label: string;
  content: 'text' | 'children' | 'none';
  props: Record<string, DesignSystemProp>;
};
export type DesignSystem = {
  systemId: string;
  version: string;
  themeContract?: number;
  name: string;
  label: string;
  components: Record<string, DesignSystemComponent>;
  elements: Record<string, { label: string }>;
  primitives?: Record<string, { label: string; shapes?: readonly string[] }>;
  sizing?: readonly string[];
};
export type DesignEditingCatalog = DesignSystem & Required<Pick<DesignSystem, 'primitives' | 'sizing'>>;

// flow.js has no custom element registrations. The UI bundle stays inside the isolated preview.
type PrimitiveRuntime = {
  createPrimitiveLayer(kind: string, inputs: DesignObject): HTMLElement;
};
const runtimes = import.meta.glob<PrimitiveRuntime>('@design-systems/*/*/flow.js', { eager: true });
const catalogs = import.meta.glob<DesignSystem>('@design-systems/*/*/catalog.json', {
  eager: true,
  import: 'default',
});
const tokens = import.meta.glob<DesignObject>('@design-systems/*/*/tokens.json', {
  eager: true,
  import: 'default',
});
const assets = import.meta.glob<string>(
  ['@design-systems/*/*/{index.js,*.css}', '!@design-systems/*/*/tokens.css'],
  {
    query: '?raw',
    import: 'default',
  },
);
type Registration = { id: string; version: string };
type Registry = { systems: readonly Registration[]; documentTheme: Registration };
const [registry] = Object.values(
  import.meta.glob<Registry>('@design-systems/registry.json', {
    eager: true,
    import: 'default',
  }),
);
if (!registry) throw Error('디자인 시스템 등록부를 찾을 수 없습니다.');
export const designSystems: readonly DesignSystem[] = registry.systems.map(({ id, version }) => {
  const entry = Object.entries(catalogs).find(([path]) =>
    path.endsWith(`/${id}/${version}/catalog.json`),
  )?.[1];
  if (!entry || entry.systemId !== id || entry.version !== version)
    throw Error('등록된 카탈로그를 찾을 수 없습니다.');
  return entry;
});

export function findDesignSystem({ systemId, version }: { systemId?: unknown; version?: unknown }) {
  return designSystems.find((system) => system.systemId === systemId && system.version === version);
}

function systemDirectory(system: DesignSystem) {
  const path = Object.keys(catalogs).find((key) => catalogs[key] === system);
  if (!path) throw Error('등록되지 않은 디자인 시스템입니다.');
  return path.slice(0, path.lastIndexOf('/'));
}

function systemTokens(system: DesignSystem) {
  const values = tokens[`${systemDirectory(system)}/tokens.json`];
  if (!values) throw Error('디자인 시스템 토큰이 없습니다.');
  return values;
}

// Historical revisions must still render their exact version, including pre-catalog themes.
export const designThemes = designSystems.filter(
  (s): s is DesignEditingCatalog => s.themeContract === 1 && !!s.primitives && !!s.sizing,
);
export const originalDesignThemeTokens: readonly DesignObject[] = designSystems
  .filter((s) => s.themeContract === undefined)
  .map(systemTokens);

export function findDesignTheme(theme: DesignJson | undefined) {
  if (!isDesignObject(theme) || Object.keys(theme).length !== 2) return;
  const system = findDesignSystem(theme);
  return system?.themeContract === 1 ? system : undefined;
}

export const defaultDesignTheme = {
  systemId: registry.documentTheme.id,
  version: registry.documentTheme.version,
};
const defaultCatalog = designThemes.find(
  (s) => s.systemId === defaultDesignTheme.systemId && s.version === defaultDesignTheme.version,
);
if (!defaultCatalog) throw Error('등록된 기본 문서 테마를 찾을 수 없습니다.');
export const designThemeComponents = defaultCatalog.components;

export function designEditingCatalog(theme?: DesignJson): DesignEditingCatalog {
  const previous = findDesignTheme(theme === undefined ? defaultDesignTheme : theme);
  const compatible = designThemes.filter((s) => s.systemId === previous?.systemId);
  const catalog =
    compatible.find((s) => s === previous) ??
    compatible.sort((a, b) => b.version.localeCompare(a.version, 'en', { numeric: true }))[0];
  if (!catalog) throw Error('편집할 수 있는 문서 테마를 찾을 수 없습니다.');
  return catalog;
}

export function withEditingTheme(blocks: readonly FlowDesignBlock[]) {
  const theme = designTheme(blocks);
  const catalog = designEditingCatalog(theme);
  return findDesignTheme(theme) === catalog ? blocks : editDesignTheme(blocks, catalog);
}

export function primitiveRuntime(theme?: DesignJson) {
  const system = findDesignTheme(theme);
  if (system?.primitives) return runtimes[`${systemDirectory(system)}/flow.js`];
}

export function resolveDesignThemeTokens(theme?: DesignJson) {
  const system = findDesignTheme(theme);
  return system && systemTokens(system);
}

export async function loadDesignSystem(system: DesignSystem) {
  const directory = systemDirectory(system);
  const script = assets[`${directory}/index.js`];
  const style = assets[`${directory}/${system.systemId}.css`];
  if (!script || !style) throw Error('디자인 시스템 파일이 없습니다.');
  const [js, css] = await Promise.all([script(), style()]);
  return { js, css };
}

export type DesignPreview = {
  system: DesignSystem;
  component: string;
  definition: DesignSystemComponent;
  caption: string;
  props: DesignObject;
  text: string;
};

function accepts(rule: DesignSystemProp | undefined, value: DesignJson) {
  if (rule?.type === 'enum') return rule.options.some((option) => option.value === value);
  return rule?.type === typeof value;
}

function validComponent(
  system: DesignSystem,
  component: string,
  props: DesignObject,
  text: DesignJson | undefined,
) {
  if (!Object.hasOwn(system.components, component)) return;
  const spec = system.components[component];
  if (!spec || (text !== undefined && (spec.content !== 'text' || typeof text !== 'string'))) return;
  for (const [key, prop] of Object.entries(props)) {
    if (!Object.hasOwn(spec.props, key) || !accepts(spec.props[key], prop)) return;
  }
  return spec;
}

export function resolveDesignPreview(
  value: DesignJson | undefined,
  theme?: DesignJson,
): DesignPreview | undefined {
  const library = asObject(value);
  if (
    Object.keys(library).some((key) => !['systemId', 'version', 'component', 'props', 'text'].includes(key))
  )
    return;
  const pinned = findDesignSystem(library);
  if (!pinned && (library.systemId !== undefined || library.version !== undefined)) return;
  const system = theme === undefined ? pinned : findDesignTheme(theme);
  const component = asText(library.component);
  if (!system || !component || (library.props !== undefined && !isDesignObject(library.props))) return;
  const props = asObject(library.props);
  // Legacy pins must remain valid when reading the same layer in earlier revisions.
  if (pinned && pinned !== system && !validComponent(pinned, component, props, library.text)) return;
  const spec = validComponent(system, component, props, library.text);
  if (!spec) return;
  const text = asText(library.text) ?? '';
  const caption = text || asText(props.label) || spec.label;
  return { system, component, definition: spec, caption, props, text };
}
