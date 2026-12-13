import type { FlowDesignBlock } from '../../../../../../domain/document/designBlock';
import { designTheme } from '../../../../../../domain/flow/editDesignTheme';
import { resolveDesignScene } from '../../../../../../domain/flow/designScene';
import { originalDesignThemeTokens, resolveDesignThemeTokens } from './designSystemCatalog';

export function resolveThemedScene(blocks: readonly FlowDesignBlock[], sc: string, st?: string | null) {
  const tokens = resolveDesignThemeTokens(designTheme(blocks));
  return resolveDesignScene(blocks, sc, st, tokens && { tokens, originals: originalDesignThemeTokens });
}
