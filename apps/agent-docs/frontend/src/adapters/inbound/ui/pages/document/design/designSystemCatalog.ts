import type { DesignJson, DesignObject } from '../../../../../../domain/document/designBlock';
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
  name: string;
  label: string;
  components: Record<string, DesignSystemComponent>;
};

// Only the catalog is eager. Never import a preview's custom elements into the editor's registry.
const catalogs = import.meta.glob<DesignSystem>('@design-systems/*/*/catalog.json', {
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
const [registry] = Object.values(
  import.meta.glob<{ systems: readonly Registration[] }>('@design-systems/registry.json', {
    eager: true,
    import: 'default',
  }),
);
export const designSystems: readonly DesignSystem[] = (registry?.systems ?? []).map(({ id, version }) => {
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

export async function loadDesignSystem(system: DesignSystem) {
  const path = Object.keys(catalogs).find((key) => catalogs[key] === system);
  if (!path) throw Error('등록되지 않은 디자인 시스템입니다.');
  const directory = path.slice(0, path.lastIndexOf('/'));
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

export function resolveDesignPreview(value: DesignJson | undefined): DesignPreview | undefined {
  const library = asObject(value);
  if (
    Object.keys(library).some((key) => !['systemId', 'version', 'component', 'props', 'text'].includes(key))
  )
    return;
  const system = findDesignSystem(library);
  const component = asText(library.component);
  if (!system || !component || !Object.hasOwn(system.components, component)) return;
  const spec = system.components[component];
  if (!spec || (library.props !== undefined && !isDesignObject(library.props))) return;
  const props = asObject(library.props);
  for (const [key, prop] of Object.entries(props)) {
    if (!Object.hasOwn(spec.props, key) || !accepts(spec.props[key], prop)) return;
  }
  if (library.text !== undefined && (spec.content !== 'text' || typeof library.text !== 'string')) return;
  const text = asText(library.text) ?? '';
  const caption = text || asText(props.label) || spec.label;
  return { system, component, definition: spec, caption, props, text };
}
