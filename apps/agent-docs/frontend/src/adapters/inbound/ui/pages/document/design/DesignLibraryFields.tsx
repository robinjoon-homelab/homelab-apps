import type { DesignJson, DesignObject } from '../../../../../../domain/document/designBlock';
import { stringValue } from '../../../../../../domain/flow/editDesign';
import { DesignProperty } from './DesignProperty';
import { findDesignSystem, resolveDesignPreview } from './designSystemCatalog';

export function DesignLibraryFields({
  library,
  theme,
  write,
}: {
  library: DesignObject;
  theme?: DesignJson;
  write: (path: string, value: string | boolean | undefined) => string | null;
}) {
  const part = resolveDesignPreview(library, theme);
  if (!part) return <p role="status">{stringValue(library.component)} 부품의 테마와 속성을 확인하세요.</p>;
  const { system, definition, props } = part;
  const original = theme === undefined ? undefined : findDesignSystem(library);
  return (
    <section aria-label="디자인 시스템 속성" className="design-inspector-group">
      <strong>
        {system.label} {system.version} · {definition.label}
      </strong>
      {original && (
        <p className="muted small">
          원본 스타일 · {original.label} {original.version}
        </p>
      )}
      {definition.content === 'text' && (
        <DesignProperty
          label="표시 문구"
          value={part.text}
          onCommit={(text) => write('library.text', text)}
        />
      )}
      {Object.entries(definition.props).map(([name, prop]) => {
        const value = props[name];
        const path = 'library.props.' + name;
        if (prop.type === 'boolean')
          return (
            <label className="design-checkbox" key={name}>
              <input
                type="checkbox"
                checked={value === true}
                onChange={(e) => write(path, e.target.checked)}
              />
              {prop.label}
            </label>
          );
        if (prop.type === 'enum')
          return (
            <label className="design-field" key={name}>
              {prop.label}
              <select value={stringValue(value)} onChange={(e) => write(path, e.target.value || undefined)}>
                <option value="">시스템 기본값</option>
                {prop.options.map((option) => (
                  <option key={option.value} value={option.value}>
                    {option.label}
                  </option>
                ))}
              </select>
            </label>
          );
        return (
          <DesignProperty
            key={name}
            label={prop.label}
            value={stringValue(value)}
            onCommit={(text) => write(path, text)}
          />
        );
      })}
    </section>
  );
}
