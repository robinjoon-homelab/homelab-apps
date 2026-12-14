import type { FlowDesignBlock } from '../../../../../../domain/document/designBlock';
import { designTheme, editDesignTheme } from '../../../../../../domain/flow/editDesignTheme';
import { designEditingCatalog, designThemes, type DesignSystem } from './designSystemCatalog';
import type { DesignMutation } from './useDesignEditHistory';

function themeKey(theme: DesignSystem) {
  return theme.systemId + '@' + theme.version;
}

type Props =
  | { blocks: readonly FlowDesignBlock[]; mutate: DesignMutation }
  | { preview: DesignSystem | undefined; onPreview: (choice?: DesignSystem) => void };

export function DesignThemePicker(props: Props) {
  const previewing = 'preview' in props;
  const selected = previewing ? props.preview : designEditingCatalog(designTheme(props.blocks));
  return (
    <label className="flow-frame-select">
      {previewing ? '테마 미리보기' : '문서 전체 테마'}
      <select
        value={selected ? themeKey(selected) : ''}
        title={
          previewing
            ? '이 문서의 모든 화면에 미리 적용합니다. 변경 사항은 저장되지 않습니다.'
            : '모든 화면과 상태에 적용하고 저장합니다.'
        }
        onChange={(event) => {
          const key = event.target.value;
          const choice = designThemes.find((item) => themeKey(item) === key);
          if (previewing) props.onPreview(choice);
          else if (choice) props.mutate((bs) => editDesignTheme(bs, choice));
        }}
      >
        {previewing && <option value="">원본 (현재 문서)</option>}
        {designThemes.map((item) => (
          <option key={themeKey(item)} value={themeKey(item)}>
            {item.label} {item.version}
          </option>
        ))}
      </select>
    </label>
  );
}
