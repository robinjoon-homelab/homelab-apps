import { isDesignObject, type DesignJson, type FlowDesignBlock } from '../document/designBlock';
import { editDesignValue } from './designValue';

export function designTheme(blocks: readonly FlowDesignBlock[]) {
  return blocks.find((block) => block.design.kind === 'settings')?.design.theme;
}

// State inserts, slot assignments and unused component definitions still need a theme when saved.
function needsTheme(value: DesignJson): boolean {
  if (Array.isArray(value)) return (value as readonly DesignJson[]).some(needsTheme);
  if (!isDesignObject(value)) return false;
  const part = value.library;
  if (value.kind === 'box' && isDesignObject(part) && (!part.systemId || !part.version)) return true;
  return Object.values(value).some(needsTheme);
}

export function requiresDesignTheme(blocks: readonly FlowDesignBlock[]) {
  return blocks.some((block) => needsTheme(block.design));
}

// Pasted layers and history merged with another author's edits can outlive the selected theme.
export function assertDesignTheme(blocks: readonly FlowDesignBlock[]) {
  if (!designTheme(blocks) && requiresDesignTheme(blocks))
    throw Error('공통 부품을 사용하려면 문서 전체 테마를 선택하세요.');
}

export function editDesignTheme(
  blocks: readonly FlowDesignBlock[],
  theme?: { systemId: string; version: string },
) {
  const settings = blocks.find((block) => block.design.kind === 'settings');
  if (!settings) throw Error('문서 설정을 찾을 수 없습니다.');
  const reference = theme && { systemId: theme.systemId, version: theme.version };
  const design = editDesignValue(settings.design, ['theme'], () => reference);
  const next = blocks.map((block) => (block === settings ? { ...block, design } : block));
  assertDesignTheme(next);
  return next;
}
