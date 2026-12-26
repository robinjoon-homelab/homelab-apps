import { describe, expect, it } from 'vitest';
import { BREAK, parseInline, plainText, textRun } from './inline';

describe('parseInline', () => {
  it('parses marks, links, doc links and breaks into runs', () => {
    expect(parseInline('a **b** *c* ~~d~~ `e` [f](https://x.dev) [g](doc:abc)<br>h')).toEqual([
      textRun('a '),
      textRun('b', { bold: true }),
      textRun(' '),
      textRun('c', { italic: true }),
      textRun(' '),
      textRun('d', { strike: true }),
      textRun(' '),
      textRun('e', { code: true }),
      textRun(' '),
      textRun('f', {}, 'https://x.dev'),
      textRun(' '),
      textRun('g', {}, 'doc:abc'),
      BREAK,
      textRun('h'),
    ]);
  });

  it('keeps a star that is surrounded by spaces', () => {
    expect(parseInline('2 * 3 = 6')).toEqual([textRun('2 * 3 = 6')]);
  });

  it('treats a run as markup only when it opens before and closes after non-space text', () => {
    expect(parseInline('** a**')).toEqual([textRun('** a**')]);
    expect(parseInline('*a *')).toEqual([textRun('*a *')]);
  });

  it('nests bold inside italic', () => {
    expect(parseInline('*a **b** c*')).toEqual([
      textRun('a ', { italic: true }),
      textRun('b', { italic: true, bold: true }),
      textRun(' c', { italic: true }),
    ]);
  });

  it('parses a triple run as bold and italic', () => {
    expect(parseInline('***x***')).toEqual([textRun('x', { bold: true, italic: true })]);
  });

  it('resolves backslash escapes and keeps unknown escapes literal', () => {
    expect(parseInline('\\*not\\* \\[x\\] \\a')).toEqual([textRun('*not* [x] \\a')]);
  });

  it('keeps code span content literal and strips one padding space', () => {
    expect(parseInline('`` `a` ``')).toEqual([textRun('`a`', { code: true })]);
    expect(parseInline('`**x**`')).toEqual([textRun('**x**', { code: true })]);
  });

  it('applies outer marks to link text and keeps inner marks', () => {
    expect(parseInline('**[a *b*](u)**')).toEqual([
      textRun('a ', { bold: true }, 'u'),
      textRun('b', { bold: true, italic: true }, 'u'),
    ]);
  });

  it('treats brackets without a destination as text', () => {
    expect(parseInline('[a] (b)')).toEqual([textRun('[a] (b)')]);
  });

  it('accepts pointy destinations and balanced parentheses', () => {
    expect(parseInline('[a](<x y>) [b](f(1))')).toEqual([
      textRun('a', {}, 'x y'),
      textRun(' '),
      textRun('b', {}, 'f(1)'),
    ]);
  });

  it('accepts br variants', () => {
    expect(parseInline('a<br/>b<BR />c')).toEqual([textRun('a'), BREAK, textRun('b'), BREAK, textRun('c')]);
  });
});

describe('plainText', () => {
  it('returns what the reader sees', () => {
    expect(plainText('**Hello** [world](https://x) `x` a<br>b \\* 2 * 3')).toBe('Hello world x a\nb * 2 * 3');
  });

  it('counts unmatched delimiters as text', () => {
    expect(plainText('**open only')).toBe('**open only');
  });
});

// The server computes the same plain text (InlineMarkdownTest lists these cases), because text anchors are offsets
// into it. Change both sides together.
describe('plainText parity with the server', () => {
  it.each([
    ['**bold** and *italic* and ~~gone~~', 'bold and italic and gone'],
    ['run `./gradlew build` first', 'run ./gradlew build first'],
    ['see [the ADR](https://example.com/adr)', 'see the ADR'],
    ['![diagram](asset:1234) caption', '!diagram caption'],
    ['2 * 3 and a ** b', '2 * 3 and a ** b'],
    ['*unclosed emphasis', '*unclosed emphasis'],
    ['literal \\*star\\* and \\[bracket]', 'literal *star* and [bracket]'],
    ['[not a link] and `unclosed', '[not a link] and `unclosed'],
    ['[**bold link**](x)', 'bold link'],
    ['*foo**bar*', 'foo**bar'],
    ['**foo*bar**', 'foo*bar'],
    ['*foo**bar**baz*', 'foobarbaz'],
    ['***a**b*', 'ab'],
    ['a**b**c***d***', 'abcd'],
    ['foo*bar*', 'foobar'],
    ['* not emphasis *', '* not emphasis *'],
    ['**a *b* c**', 'a b c'],
    ['a\\qb and \\\\ and \\', 'a\\qb and \\ and \\'],
    ['`` a ` b `` and ` `', 'a ` b and  '],
    ['x<BR>y<br  />z<br\t/>w<bra>', 'x\ny\nz\nw<bra>'],
    ['~single~ and ~~~three~~~ and ~~two~~', '~single~ and ~~~three~~~ and two'],
    ['_under_ stays', '_under_ stays'],
    ['[outer [inner](a) text](b)', 'outer [inner](a) text'],
    ['[a](<dest with space>) and [b](c(d)e)', 'a and b'],
    ['[a](b c) and [x](y', '[a](b c) and [x](y'],
    ['[link `code]` x](y)', 'link code] x'],
    ['line\nbreak', 'line\nbreak'],
    ['`code with *star*` and *em*', 'code with *star* and em'],
    ['***', '***'],
    ['**a**b**', 'ab**'],
    ['\u00a0*nbsp*\u00a0', '\u00a0nbsp\u00a0'],
  ])('%j', (markdown, expected) => {
    expect(plainText(markdown)).toBe(expected);
  });
});
