import { ApiError } from '../../../application/apiError';

export type Json = Readonly<Record<string, unknown>>;

/** 서버는 값이 없거나 기본값이면 필드를 뺀다. 읽는 쪽에서 기본값을 정하고, 형식이 다르면 추측하지 않고 멈춘다. */
export class Reader {
  constructor(
    private readonly source: Json,
    private readonly where: string,
  ) {}

  static of(value: unknown, where: string): Reader {
    if (typeof value !== 'object' || value === null || Array.isArray(value)) fail(where, '객체');
    return new Reader(value as Json, where);
  }

  has(name: string): boolean {
    return this.source[name] !== undefined && this.source[name] !== null;
  }

  text(name: string, fallback?: string): string {
    return this.maybeText(name) ?? fallback ?? fail(this.path(name), '글자');
  }

  maybeText(name: string): string | undefined {
    if (!this.has(name)) return undefined;
    const value = this.source[name];
    return typeof value === 'string' ? value : fail(this.path(name), '글자');
  }

  number(name: string, fallback?: number): number {
    return this.maybeNumber(name) ?? fallback ?? fail(this.path(name), '숫자');
  }

  maybeNumber(name: string): number | undefined {
    if (!this.has(name)) return undefined;
    const value = this.source[name];
    return typeof value === 'number' ? value : fail(this.path(name), '숫자');
  }

  flag(name: string): boolean {
    if (!this.has(name)) return false;
    const value = this.source[name];
    return typeof value === 'boolean' ? value : fail(this.path(name), '참·거짓');
  }

  oneOf<T extends string>(name: string, values: Readonly<Record<T, unknown>>, fallback?: T): T {
    return this.maybeOneOf(name, values) ?? fallback ?? fail(this.path(name), '값');
  }

  maybeOneOf<T extends string>(name: string, values: Readonly<Record<T, unknown>>): T | undefined {
    const value = this.maybeText(name);
    if (value === undefined) return undefined;
    return Object.hasOwn(values, value)
      ? (value as T)
      : fail(this.path(name), Object.keys(values).join(', '));
  }

  raw(name: string): unknown {
    return this.source[name] ?? undefined;
  }

  object(name: string): Reader {
    return Reader.of(this.source[name], this.path(name));
  }

  list<T>(name: string, read: (item: Reader) => T): readonly T[] {
    return this.items(name).map((item, index) => read(Reader.of(item, `${this.path(name)}[${index}]`)));
  }

  texts(name: string): readonly string[] {
    return this.items(name).map((item) =>
      typeof item === 'string' ? item : fail(this.path(name), '글자 목록'),
    );
  }

  numbers(name: string): readonly number[] {
    return this.items(name).map((item) =>
      typeof item === 'number' ? item : fail(this.path(name), '숫자 목록'),
    );
  }

  entries(name: string): readonly (readonly [string, unknown])[] {
    return this.has(name) ? Object.entries(this.object(name).source) : [];
  }

  private items(name: string): readonly unknown[] {
    if (!this.has(name)) return [];
    const value = this.source[name];
    return Array.isArray(value) ? value : fail(this.path(name), '목록');
  }

  private path(name: string): string {
    return `${this.where}.${name}`;
  }
}

export function readList<T>(value: unknown, where: string, read: (item: Reader) => T): readonly T[] {
  return new Reader({ items: value }, where).list('items', read);
}

function fail(where: string, expected: string): never {
  throw new ApiError('unreadable', `${where}: ${expected}이어야 합니다.`);
}
