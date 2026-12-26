import type { Block } from './block';

/** Text of a block for search, anchors and previews. */
export function blockPlainText(block: Block): string {
  switch (block.type) {
    case 'flowSettings':
      return '';
    case 'flowDesign':
      return [block.design.name, block.design.entry, block.design.description]
        .filter((value) => typeof value === 'string')
        .join(' ');
    case 'flowScreen':
      return `${block.name} ${block.entry} ${block.desc}`;
    case 'flowElement':
      return `${block.label} ${block.value} ${block.desc}`;
  }
}

/** One-line preview of a block for conflict cards. */
export function blockPreview(block: Block, maxLength = 120): string {
  const text = blockPlainText(block).replace(/\s+/g, ' ').trim();
  return text.length > maxLength ? `${text.slice(0, maxLength - 1)}…` : text;
}
