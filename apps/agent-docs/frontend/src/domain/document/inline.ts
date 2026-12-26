import { mathAt } from './math';
/**
 * Inline text is stored as a GFM inline markdown string. This module converts it to a flat inline AST
 * (text runs with marks and an optional link). The parser implements the platform subset:
 * `**bold**`, `*italic*`, `~~strike~~`, `` `code` ``, `[text](url)`, `[title](doc:<id>)`, `<br>`, and
 * backslash escapes. Mentions (`@login`) stay plain text. `_` is never emphasis on this platform.
 */

export type InlineMarks = {
  readonly bold: boolean;
  readonly italic: boolean;
  readonly strike: boolean;
  readonly code: boolean;
};

export type InlineRun =
  | {
      readonly kind: 'text';
      readonly text: string;
      readonly marks: InlineMarks;
      readonly href: string | null;
    }
  | { readonly kind: 'break' };

export type Inline = readonly InlineRun[];

const BOLD = 1;
const ITALIC = 2;
const STRIKE = 4;
const CODE = 8;

export const NO_MARKS: InlineMarks = { bold: false, italic: false, strike: false, code: false };

export function marksOf(partial: Partial<InlineMarks>): InlineMarks {
  return { ...NO_MARKS, ...partial };
}

export function textRun(
  text: string,
  marks: Partial<InlineMarks> = {},
  href: string | null = null,
): InlineRun {
  return { kind: 'text', text, marks: marksOf(marks), href };
}

export const BREAK: InlineRun = { kind: 'break' };

function toBits(marks: InlineMarks): number {
  return (
    (marks.bold ? BOLD : 0) |
    (marks.italic ? ITALIC : 0) |
    (marks.strike ? STRIKE : 0) |
    (marks.code ? CODE : 0)
  );
}

function fromBits(bits: number): InlineMarks {
  return {
    bold: (bits & BOLD) !== 0,
    italic: (bits & ITALIC) !== 0,
    strike: (bits & STRIKE) !== 0,
    code: (bits & CODE) !== 0,
  };
}

/* ---------------------------------------------------------------------------------------------- */
/* Character model of the parser's output.                                                         */
/* ---------------------------------------------------------------------------------------------- */

type Char = { readonly ch: string; readonly bits: number; readonly href: string | null };

const BREAK_CHAR = '\n';

function toChars(inline: Inline): Char[] {
  const chars: Char[] = [];
  for (const run of inline) {
    if (run.kind === 'break') {
      chars.push({ ch: BREAK_CHAR, bits: 0, href: null });
      continue;
    }
    const bits = toBits(run.marks);
    for (const ch of run.text) chars.push({ ch, bits, href: run.href });
  }
  return chars;
}

function fromChars(chars: readonly Char[]): InlineRun[] {
  const runs: InlineRun[] = [];
  let buffer = '';
  let current: Char | null = null;
  const flush = (): void => {
    if (current !== null && buffer !== '') runs.push(textRun(buffer, fromBits(current.bits), current.href));
    buffer = '';
  };
  for (const char of chars) {
    if (char.ch === BREAK_CHAR) {
      flush();
      current = null;
      runs.push(BREAK);
      continue;
    }
    if (current === null || current.bits !== char.bits || current.href !== char.href) {
      flush();
      current = char;
    }
    buffer += char.ch;
  }
  flush();
  return runs;
}

export function inlinePlainText(inline: Inline): string {
  return inline.map((run) => (run.kind === 'break' ? '\n' : run.text)).join('');
}

/* ---------------------------------------------------------------------------------------------- */
/* Parser                                                                                          */
/* ---------------------------------------------------------------------------------------------- */

type Node =
  | { t: 'text'; text: string; bits: number }
  | { t: 'code'; text: string; bits: number }
  | { t: 'break'; bits: number }
  | { t: 'link'; href: string; children: Char[]; bits: number }
  | Delim;

type Delim = {
  t: 'delim';
  ch: '*' | '~';
  remaining: number;
  readonly length: number;
  readonly canOpen: boolean;
  readonly canClose: boolean;
  bits: number;
};

const ASCII_PUNCTUATION = /[!-/:-@[-`{-~]/;
const BR_TAG = /^<br\s*\/?>/i;

function isWhitespace(ch: string | undefined): boolean {
  return ch === undefined || /\s/.test(ch);
}

function runLength(source: string, start: number, ch: string): number {
  let end = start;
  while (source[end] === ch) end++;
  return end - start;
}

/** Finds the closing backtick run of exactly `length` backticks; returns its index or -1. */
function findCodeClose(source: string, from: number, length: number): number {
  let index = source.indexOf('`', from);
  while (index !== -1) {
    const run = runLength(source, index, '`');
    if (run === length) return index;
    index = source.indexOf('`', index + run);
  }
  return -1;
}

function normalizeCodeContent(raw: string): string {
  const content = raw.replace(/\n/g, ' ');
  if (content.length >= 2 && content.startsWith(' ') && content.endsWith(' ') && content.trim() !== '') {
    return content.slice(1, -1);
  }
  return content;
}

/** Index of the `]` matching the `[` at `open`, skipping escapes and code spans; -1 if none. */
function findLinkTextEnd(source: string, open: number): number {
  let depth = 0;
  let index = open;
  while (index < source.length) {
    const ch = source[index];
    if (ch === '\\' && ASCII_PUNCTUATION.test(source[index + 1] ?? '')) {
      index += 2;
      continue;
    }
    if (ch === '`') {
      const run = runLength(source, index, '`');
      const close = findCodeClose(source, index + run, run);
      index = close === -1 ? index + run : close + run;
      continue;
    }
    if (ch === '[') depth++;
    if (ch === ']') {
      depth--;
      if (depth === 0) return index;
    }
    index++;
  }
  return -1;
}

type Destination = { readonly href: string; readonly end: number };

function unescapePunctuation(text: string): string {
  return text.replace(/\\([!-/:-@[-`{-~])/g, '$1');
}

/** Parses `(dest)` starting at the `(`; supports `<...>` and bare destinations with balanced parens. */
function parseDestination(source: string, open: number): Destination | null {
  if (source[open] !== '(') return null;
  let index = open + 1;
  if (source[index] === '<') {
    const close = source.indexOf('>', index + 1);
    if (close === -1 || source[close + 1] !== ')') return null;
    const raw = source.slice(index + 1, close);
    if (/[<\n]/.test(raw.replace(/\\[<>]/g, ''))) return null;
    return { href: unescapePunctuation(raw), end: close + 2 };
  }
  let depth = 0;
  const start = index;
  while (index < source.length) {
    const ch = source[index] ?? '';
    if (ch === '\\' && ASCII_PUNCTUATION.test(source[index + 1] ?? '')) {
      index += 2;
      continue;
    }
    if (/\s/.test(ch)) return null;
    if (ch === '(') depth++;
    if (ch === ')') {
      if (depth === 0) return { href: unescapePunctuation(source.slice(start, index)), end: index + 1 };
      depth--;
    }
    index++;
  }
  return null;
}

type Scan = { readonly node: Node; readonly next: number };

function scanBackslash(source: string, index: number): Scan {
  const next = source[index + 1];
  if (next !== undefined && ASCII_PUNCTUATION.test(next)) {
    return { node: { t: 'text', text: next, bits: 0 }, next: index + 2 };
  }
  return { node: { t: 'text', text: '\\', bits: 0 }, next: index + 1 };
}

function scanBackticks(source: string, index: number): Scan {
  const run = runLength(source, index, '`');
  const close = findCodeClose(source, index + run, run);
  if (close === -1) return { node: { t: 'text', text: '`'.repeat(run), bits: 0 }, next: index + run };
  const text = normalizeCodeContent(source.slice(index + run, close));
  return { node: { t: 'code', text, bits: 0 }, next: close + run };
}

function scanDelimiter(source: string, index: number, ch: '*' | '~'): Scan {
  const length = runLength(source, index, ch);
  const before = index === 0 ? undefined : source[index - 1];
  const after = source[index + length];
  if (ch === '~' && length !== 2) {
    return { node: { t: 'text', text: '~'.repeat(length), bits: 0 }, next: index + length };
  }
  const delim: Delim = {
    t: 'delim',
    ch,
    remaining: length,
    length,
    canOpen: !isWhitespace(after),
    canClose: !isWhitespace(before),
    bits: 0,
  };
  return { node: delim, next: index + length };
}

function scanLink(source: string, index: number, inLink: boolean): Scan | null {
  if (inLink) return null;
  const textEnd = findLinkTextEnd(source, index);
  if (textEnd === -1) return null;
  const destination = parseDestination(source, textEnd + 1);
  if (destination === null) return null;
  const children = toChars(parseWithin(source.slice(index + 1, textEnd), true));
  return { node: { t: 'link', href: destination.href, children, bits: 0 }, next: destination.end };
}

function scanAt(source: string, index: number, inLink: boolean): Scan | null {
  const ch = source[index];
  const math = ch === '$' ? mathAt(source, index) : null;
  if (math !== null)
    return { node: { t: 'text', text: source.slice(index, math.to), bits: 0 }, next: math.to };
  if (ch === '\\') return scanBackslash(source, index);
  if (ch === '`') return scanBackticks(source, index);
  if (ch === '*' || ch === '~') return scanDelimiter(source, index, ch);
  if (ch === '\n') return { node: { t: 'break', bits: 0 }, next: index + 1 };
  if (ch === '<') {
    const match = BR_TAG.exec(source.slice(index));
    if (match !== null) return { node: { t: 'break', bits: 0 }, next: index + match[0].length };
  }
  if (ch === '[') return scanLink(source, index, inLink);
  return null;
}

function tokenize(source: string, inLink: boolean): Node[] {
  const nodes: Node[] = [];
  let text = '';
  let index = 0;
  while (index < source.length) {
    const scan = scanAt(source, index, inLink);
    if (scan === null) {
      text += source[index] ?? '';
      index++;
      continue;
    }
    if (text !== '') nodes.push({ t: 'text', text, bits: 0 });
    text = '';
    nodes.push(scan.node);
    index = scan.next;
  }
  if (text !== '') nodes.push({ t: 'text', text, bits: 0 });
  return nodes;
}

/** CommonMark "rule of 3": a run that can both open and close must not pair into a multiple of 3. */
function canPair(opener: Delim, closer: Delim): boolean {
  if (opener.ch !== closer.ch || opener.remaining === 0) return false;
  if (opener.ch === '~') return opener.remaining === 2 && closer.remaining === 2;
  if (opener.canClose || closer.canOpen) {
    const sum = opener.length + closer.length;
    if (sum % 3 === 0 && !(opener.length % 3 === 0 && closer.length % 3 === 0)) return false;
  }
  return true;
}

function applyBits(nodes: Node[], from: number, to: number, bits: number): void {
  for (let index = from + 1; index < to; index++) {
    const node = nodes[index];
    if (node !== undefined) node.bits |= bits;
  }
}

function matchCloser(nodes: Node[], stack: number[], closerIndex: number): void {
  const closer = nodes[closerIndex] as Delim;
  while (closer.remaining > 0) {
    let position = stack.length - 1;
    while (position >= 0 && !canPair(nodes[stack[position] ?? -1] as Delim, closer)) position--;
    if (position < 0) return;
    const openerIndex = stack[position] ?? -1;
    const opener = nodes[openerIndex] as Delim;
    const use = closer.ch === '~' ? 2 : opener.remaining >= 2 && closer.remaining >= 2 ? 2 : 1;
    applyBits(nodes, openerIndex, closerIndex, closer.ch === '~' ? STRIKE : use === 2 ? BOLD : ITALIC);
    opener.remaining -= use;
    closer.remaining -= use;
    stack.splice(opener.remaining === 0 ? position : position + 1);
  }
}

function processEmphasis(nodes: Node[]): void {
  const stack: number[] = [];
  nodes.forEach((node, index) => {
    if (node.t !== 'delim') return;
    if (node.canClose) matchCloser(nodes, stack, index);
    if (node.remaining > 0 && node.canOpen) stack.push(index);
  });
}

function flatten(nodes: readonly Node[]): Char[] {
  const chars: Char[] = [];
  const pushText = (text: string, bits: number, href: string | null = null): void => {
    for (const ch of text) chars.push({ ch, bits, href });
  };
  for (const node of nodes) {
    if (node.t === 'text') pushText(node.text, node.bits);
    if (node.t === 'code') pushText(node.text, node.bits | CODE);
    if (node.t === 'delim') pushText(node.ch.repeat(node.remaining), node.bits);
    if (node.t === 'break') chars.push({ ch: BREAK_CHAR, bits: 0, href: null });
    if (node.t === 'link') {
      for (const child of node.children) {
        chars.push(
          child.ch === BREAK_CHAR ? child : { ...child, bits: child.bits | node.bits, href: node.href },
        );
      }
    }
  }
  return chars;
}

function parseWithin(source: string, inLink: boolean): InlineRun[] {
  const nodes = tokenize(source, inLink);
  processEmphasis(nodes);
  return fromChars(flatten(nodes));
}

export function parseInline(markdown: string): Inline {
  return parseWithin(markdown, false);
}

/** What the reader sees; anchors use offsets into this string. */
export function plainText(markdown: string): string {
  return inlinePlainText(parseInline(markdown));
}
