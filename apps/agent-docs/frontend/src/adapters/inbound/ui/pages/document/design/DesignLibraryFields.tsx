import type { DesignObject } from '../../../../../../domain/document/designBlock';
import { stringValue } from '../../../../../../domain/flow/editDesign';
import { DesignProperty } from './DesignProperty';
import { resolveDesignPreview } from './designSystemCatalog';

export function DesignLibraryFields({
  library,
  write,
}: {
  library: DesignObject;
  write: (path: string, value: string | boolean | undefined) => string | null;
}) {
  const part = resolveDesignPreview(library);
  if (!part)
    return (
      <p role="status">
        {stringValue(library.systemId)} {stringValue(library.version)}의 {stringValue(library.component)} 부품
        정보를 확인하세요.
      </p>
    );
  const { system, definition, props } = part;
  return (
    <section aria-label="디자인 시스템 속성" className="design-inspector-group">
      <strong>
        {system.label} {system.version} · {definition.label}
      </strong>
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
