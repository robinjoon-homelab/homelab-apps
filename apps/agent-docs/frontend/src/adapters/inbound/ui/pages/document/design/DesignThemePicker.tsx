import type { FlowDesignBlock } from '../../../../../../domain/document/designBlock';
import {
  designTheme,
  editDesignTheme,
  requiresDesignTheme,
} from '../../../../../../domain/flow/editDesignTheme';
import { designThemes, findDesignTheme, type DesignSystem } from './designSystemCatalog';
import type { DesignMutation } from './useDesignEditHistory';

function themeKey(theme: DesignSystem) {
  return theme.systemId + '@' + theme.version;
}

type Props =
  | { blocks: readonly FlowDesignBlock[]; mutate: DesignMutation }
  | { preview: DesignSystem | undefined; onPreview: (choice?: DesignSystem) => void };

export function DesignThemePicker(props: Props) {
  const previewing = 'preview' in props;
  const theme = previewing ? undefined : designTheme(props.blocks);
  const selected = previewing ? props.preview : findDesignTheme(theme);
  const required = !previewing && requiresDesignTheme(props.blocks);
  const value = selected ? themeKey(selected) : theme === undefined ? '' : 'unknown';
  return (
    <label className="flow-frame-select">
      {previewing ? '테마 미리보기' : '문서 전체 테마'}
      <select
        value={value}
        title={
          previewing
            ? '이 문서의 모든 화면에 미리 적용합니다. 변경 사항은 저장되지 않습니다.'
            : required
              ? '공통 부품을 사용 중이라 테마를 해제할 수 없습니다.'
              : '원본 스타일을 고르면 기존 요소의 모양과 부품별 버전으로 돌아갑니다.'
        }
        onChange={(event) => {
          const key = event.target.value;
          const choice = designThemes.find((item) => themeKey(item) === key);
          if (!choice && key) return;
          if (previewing) props.onPreview(choice);
          else props.mutate((bs) => editDesignTheme(bs, choice));
        }}
      >
        {value === 'unknown' && (
          <option value="unknown" disabled>
            지원하지 않는 테마
          </option>
        )}
        <option value="" disabled={required}>
          {previewing ? '원본 (현재 문서)' : required ? '원본 스타일 (공통 부품 사용 중)' : '원본 스타일'}
        </option>
        {designThemes.map((item) => (
          <option key={themeKey(item)} value={themeKey(item)}>
            {item.label} {item.version}
          </option>
        ))}
      </select>
    </label>
  );
}
