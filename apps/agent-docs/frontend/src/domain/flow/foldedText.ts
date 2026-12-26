const LENGTH = 200;
const LINES = 5;
/** How much of the shared text stays in front of the first difference. */
const LEAD = 60;

function firstDifference(a: string, b: string): number {
  const shared = Math.min(a.length, b.length);
  for (let index = 0; index < shared; index++) if (a[index] !== b[index]) return index;
  return shared;
}

/** Keeps the two halves of one character together. */
function boundary(text: string, index: number): number {
  const code = text.charCodeAt(index);
  return code >= 0xdc00 && code <= 0xdfff ? index - 1 : index;
}

function window(text: string, start: number): string {
  const lines = text.slice(start).split('\n', LINES).join('\n');
  return lines.slice(0, boundary(lines, LENGTH));
}

/**
 * The part of a long text to show while it is folded, or the text itself when it is short. Next to the other side of a
 * comparison it is the part where the two begin to differ; otherwise two different texts could look the same.
 */
export function foldedText(text: string, other?: string): string {
  const head = window(text, 0);
  if (head === text) return text;
  const difference = other === undefined ? 0 : firstDifference(text, other);
  if (other === undefined || difference + LEAD <= head.length) return `${head}…`;
  const line = text.lastIndexOf('\n', difference - 1) + 1;
  // A text that ends where the other goes on has nothing on that line, so its last words are shown instead.
  const start = boundary(text, Math.max(line < text.length ? line : 0, difference - LEAD));
  const part = window(text, start);
  return `${start === 0 ? '' : '…'}${part}${start + part.length === text.length ? '' : '…'}`;
}
