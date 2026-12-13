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

export function DesignThemePicker({
  blocks,
  mutate,
}: {
  blocks: readonly FlowDesignBlock[];
  mutate: DesignMutation;
}) {
  const theme = designTheme(blocks);
  const selected = findDesignTheme(theme);
  const required = requiresDesignTheme(blocks);
  const value = selected ? themeKey(selected) : theme === undefined ? '' : 'unknown';
  return (
    <label className="flow-frame-select">
      문서 전체 테마
      <select
        value={value}
        title={
          required
            ? '공통 부품을 사용 중이라 테마를 해제할 수 없습니다.'
            : '원본 스타일을 고르면 기존 요소의 모양과 부품별 버전으로 돌아갑니다.'
        }
        onChange={(event) => {
          const key = event.target.value;
          const choice = designThemes.find((item) => themeKey(item) === key);
          if (choice || !key) mutate((bs) => editDesignTheme(bs, choice));
        }}
      >
        {value === 'unknown' && (
          <option value="unknown" disabled>
            지원하지 않는 테마
          </option>
        )}
        <option value="" disabled={required}>
          {required ? '원본 스타일 (공통 부품 사용 중)' : '원본 스타일'}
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
