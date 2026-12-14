import { expect, it } from 'vitest';
import { designThemeComponents, resolveDesignPreview, type DesignSystemProp } from './designSystemCatalog';

function examples(rule: DesignSystemProp) {
  if (rule.type === 'enum') return rule.options.map((option) => option.value);
  return rule.type === 'boolean' ? [true, false] : ['입력한 값'];
}

it('requires a pinned component to work again after the document theme is removed', () => {
  const theme = { systemId: 'homelab', version: '0.3.0' };
  const pin = { systemId: 'minimal', version: '0.1.0' };
  const grid = { component: 'hl-grid', props: { columns: '2' } };
  expect(resolveDesignPreview(grid, theme)?.component).toBe('hl-grid');
  expect(resolveDesignPreview({ ...pin, ...grid }, theme)).toBeUndefined();
  const button = { ...pin, component: 'wa-button', text: '확인', props: { size: 's' } };
  expect(resolveDesignPreview(button, theme)?.system.systemId).toBe('homelab');
  expect(resolveDesignPreview(button)?.system.systemId).toBe('minimal');
  expect(resolveDesignPreview({ ...button, props: { size: 'huge' } }, theme)).toBeUndefined();
  expect(resolveDesignPreview({ ...button, component: 'wa-input' }, theme)).toBeUndefined();
});

it.each([
  { systemId: 'homelab', version: '0.4.0' },
  { systemId: 'minimal', version: '0.3.0' },
  { systemId: 'homelab', version: '0.3.0' },
  { systemId: 'minimal', version: '0.2.0' },
])('supports every shared component and option in $systemId $version', (theme) => {
  const parts = Object.entries(designThemeComponents);
  expect(parts).toHaveLength(11);
  for (const [component, spec] of parts) {
    const library = { component, ...(spec.content === 'text' && { text: '문구' }) };
    const preview = resolveDesignPreview(library, theme);
    expect(preview?.definition).toEqual(spec);
    expect(preview?.text).toBe(library.text ?? '');
    for (const [name, rule] of Object.entries(spec.props)) {
      for (const value of examples(rule)) {
        const props = { [name]: value };
        expect(resolveDesignPreview({ ...library, props }, theme)?.props).toEqual(props);
      }
    }
  }
});
