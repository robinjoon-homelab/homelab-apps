import type { Piece } from '../flow/flow';

export type Drawing =
  | { readonly kind: 'text'; readonly text: string }
  | { readonly kind: 'image'; readonly asset: string }
  /** `box`가 없으면 경로를 1단위 1px로 그리고 크기는 그린 뒤에 잰다. */
  | { readonly kind: 'path'; readonly d: string; readonly box?: number }
  | {
      readonly kind: 'shape';
      readonly shape: 'circle' | 'ellipse' | 'rect' | 'line';
      readonly width: number;
      readonly height: number;
      readonly radius: number;
    }
  | { readonly kind: 'unreadable'; readonly text: string };

const ICON_SIZE = 24;
const DEFAULT_SIZE = 24;
const MAX_SIZE = 4096;
const pathData = /^\s*[Mm][\d\s.,+\-eMmZzLlHhVvCcSsQqTtAa]*$/;

/** 예외 조각의 값을 읽는다. 형식은 웹 계약의 `부품 모양`에 있다. */
export function readPiece(piece: Piece): Drawing {
  const unreadable = { kind: 'unreadable', text: `${piece.kind} ${piece.content}` } as const;
  switch (piece.kind) {
    case 'TEXT':
      return { kind: 'text', text: piece.content };
    case 'IMAGE':
      return { kind: 'image', asset: piece.content };
    case 'ICON':
      return pathData.test(piece.content) ? { kind: 'path', d: piece.content, box: ICON_SIZE } : unreadable;
    case 'VECTOR':
      return pathData.test(piece.content) ? { kind: 'path', d: piece.content } : unreadable;
    case 'SHAPE':
      return shape(piece.content) ?? unreadable;
    case 'BOX':
      return box(piece.content) ?? unreadable;
    default:
      return unreadable;
  }
}

function numbers(words: readonly string[], most: number): readonly number[] | null {
  const read = words.map((word) => (/^\d+(\.\d+)?$/.test(word) ? Number(word) : Number.NaN));
  return read.length <= most && read.every((value) => value <= MAX_SIZE) ? read : null;
}

function shape(content: string): Drawing | null {
  const [name, ...rest] = content.trim().split(/\s+/);
  const limits = { circle: 1, ellipse: 2, rect: 3, line: 1 } as const;
  if (name === undefined || !Object.hasOwn(limits, name)) return null;
  const known = name as keyof typeof limits;
  const sizes = numbers(rest, limits[known]);
  if (sizes === null) return null;
  const [width = DEFAULT_SIZE, height = width, radius = 0] = sizes;
  return { kind: 'shape', shape: known, width, height, radius };
}

function box(content: string): Drawing | null {
  const sizes = numbers(content.trim().split(/\s+/), 3);
  const [width, height = width, radius = 0] = sizes ?? [];
  return width === undefined || height === undefined
    ? null
    : { kind: 'shape', shape: 'rect', width, height, radius };
}
