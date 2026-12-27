import type { Kit, Part, Token } from '../../../../domain/kit/kit';
import { maxBytes } from '../../../../domain/look/allowed';
import type { MarkupElement } from '../../../../domain/look/markup';
import { filterMarkup } from '../../../../domain/look/markup';
import type { Removal } from '../../../../domain/look/removal';
import { byteLength } from '../../../../domain/look/removal';
import { filterCss } from '../../../../domain/look/style';
import { isUsableToken } from '../../../../domain/look/value';
import { parseMarkup } from './parseMarkup';

/** 거르기를 마친 부품. 같은 부품을 천 번 그려도 HTML과 CSS는 한 번만 읽는다. */
export interface PreparedPart {
  readonly part: Part;
  readonly root: MarkupElement | null;
  readonly sheet: CSSStyleSheet;
  readonly removed: readonly Removal[];
}

/** 그릴 준비를 마친 디자인 시스템 버전 하나. */
export class PreparedKit {
  readonly tokenSheet: CSSStyleSheet;
  readonly refusedTokens: readonly Token[];
  private readonly tokenNames: ReadonlySet<string>;
  private readonly parts: ReadonlyMap<string, Part>;
  private readonly prepared = new Map<string, PreparedPart>();

  constructor(kit: Pick<Kit, 'tokens' | 'parts'>) {
    const usable = kit.tokens.filter((token) => isUsableToken(token.name, token.value));
    this.refusedTokens = kit.tokens.filter((token) => !usable.includes(token));
    this.tokenNames = new Set(usable.map((token) => token.name));
    this.tokenSheet = sheetOfTokens(usable);
    this.parts = new Map(kit.parts.map((part) => [part.id, part]));
  }

  part(id: string): PreparedPart | undefined {
    const known = this.prepared.get(id);
    if (known !== undefined) return known;
    const part = this.parts.get(id);
    if (part === undefined) return undefined;
    const prepared = this.prepare(part);
    this.prepared.set(id, prepared);
    return prepared;
  }

  private prepare(part: Part): PreparedPart {
    const { html, css } = part.look ?? { html: '', css: '' };
    const style = filterCss(css, this.tokenNames);
    const sheet = new CSSStyleSheet();
    sheet.replaceSync(style.css);
    if (byteLength(html) > maxBytes.html) {
      return { part, root: null, sheet, removed: [{ what: 'size', text: 'HTML' }, ...style.removed] };
    }
    const markup = filterMarkup(parseMarkup(html), part, this.tokenNames);
    return { part, root: markup.root, sheet, removed: [...markup.removed, ...style.removed] };
  }
}

/** 값을 글자로 이어 붙이지 않고 하나씩 넣는다. 거르기에 틈이 있어도 다른 규칙이 생기지 않는다. */
function sheetOfTokens(tokens: readonly Token[]): CSSStyleSheet {
  const sheet = new CSSStyleSheet();
  sheet.replaceSync(':host {}');
  const rule = sheet.cssRules[0] as CSSStyleRule;
  for (const token of tokens) rule.style.setProperty(`--${token.name}`, token.value);
  return sheet;
}

const kits = new WeakMap<Kit, PreparedKit>();

export function preparedKit(kit: Kit): PreparedKit {
  const known = kits.get(kit);
  if (known !== undefined) return known;
  const prepared = new PreparedKit(kit);
  kits.set(kit, prepared);
  return prepared;
}
