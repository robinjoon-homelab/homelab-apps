import { describe, expect, it } from 'vitest';
import type { PartInput } from '../kit/kit';
import type { ParsedElement } from './markup';
import { canMarkHost } from './allowed';
import { attaches, fill, filterMarkup, holds } from './markup';

const input = (name: string, type: PartInput['type']): PartInput => ({
  name,
  type,
  options: [],
  required: false,
});
const part = { inputs: [input('label', 'TEXT'), input('photo', 'IMAGE'), input('wide', 'FLAG')] };
const element = (
  tag: string,
  attributes: Record<string, string> = {},
  children: ParsedElement['children'] = [],
  svg = false,
): ParsedElement => ({ tag, svg, attributes: Object.entries(attributes), children });
const filter = (...roots: (ParsedElement | string)[]) => filterMarkup(roots, part, new Set(['ink']));

describe('부품 HTML 거르기', () => {
  it('허용한 태그와 속성을 남기고 입력값 자리를 기억한다', () => {
    const { root, removed } = filter(
      element('button', { class: 'b', 'aria-label': '{{label}}', 'data-when': 'label=저장' }, ['{{label}}']),
    );
    expect(removed).toEqual([]);
    expect(root).toMatchObject({
      tag: 'button',
      attributes: [
        ['class', 'b'],
        ['aria-label', '{{label}}'],
      ],
      when: { input: 'label', equals: '저장' },
      children: ['{{label}}'],
    });
  });

  it.each(['script', 'iframe', 'object', 'style', 'link', 'form', 'template', 'video'])(
    '%s 태그는 안에 든 것까지 뺀다',
    (tag) => {
      const { root, removed } = filter(element('div', {}, [element(tag, {}, ['alert(1)']), '남은 글자']));
      expect(root?.children).toEqual(['남은 글자']);
      expect(removed).toEqual([{ what: 'tag', text: tag }]);
    },
  );

  it.each([
    ['onclick', 'alert(1)'],
    ['onload', 'alert(1)'],
    ['style', 'position:fixed'],
    ['href', 'javascript:alert(1)'],
    ['id', 'root'],
    ['srcdoc', '<script>'],
    ['formaction', 'https://evil.example'],
    ['name', 'x'],
  ])('%s 속성을 뺀다', (name, value) => {
    const { root, removed } = filter(element('button', { [name]: value }));
    expect(root?.attributes).toEqual([]);
    expect(removed).toEqual([{ what: 'attribute', text: `button ${name}` }]);
  });

  it('이미지는 이미지 입력값 하나로만 받는다', () => {
    expect(filter(element('img', { src: '{{photo}}', alt: '사진' })).root).toMatchObject({ image: 'photo' });
    for (const src of ['https://evil.example/x.png', '{{label}}', '{{photo}}?track=1', 'data:image/png,x']) {
      const { root, removed } = filter(element('img', { src }));
      expect(root?.image).toBeUndefined();
      expect(removed.map((removal) => removal.what)).toEqual(['attributeValue']);
    }
  });

  it('SVG 색에는 토큰만 받고 외부 참조를 받지 않는다', () => {
    const path = (fill: string) => filter(element('svg', {}, [element('path', { fill }, [], true)], true));
    expect(path('var(--ink)').removed).toEqual([]);
    expect(path('none').removed).toEqual([]);
    expect(path('url(https://evil.example#x)').removed).toHaveLength(1);
    expect(path('#f00').removed).toHaveLength(1);
  });

  it('바깥 요소가 하나가 아니면 그리지 않는다', () => {
    expect(filter(element('p'), element('p')).root).toBeNull();
    expect(filter('글자만').root).toBeNull();
    expect(filter().root).toBeNull();
    expect(filter(' ', element('p'), '\n').root).not.toBeNull();
  });

  it('부품에 없는 입력값을 쓰면 알린다', () => {
    expect(filter(element('p', {}, ['{{title}}'])).removed).toEqual([{ what: 'inputName', text: 'title' }]);
  });
});

describe('호스트 속성이 되는 입력값 이름', () => {
  it('이벤트와 브라우저가 뜻을 아는 이름만 거절한다', () => {
    for (const name of ['on', 'one-line', 'variant', 'wide', 'on-2']) expect(canMarkHost(name)).toBe(true);
    for (const name of ['onclick', 'onpointerdown', 'style', 'state', 'data-x', 'aria-label', 'Wide']) {
      expect(canMarkHost(name)).toBe(false);
    }
  });

  it('붙이지 못하는 선택지는 걸러낸 목록에 넣는다', () => {
    const inputs = [input('onclick', 'CHOICE'), input('style', 'TEXT')];
    expect(filterMarkup([element('p')], { inputs }, new Set()).removed).toEqual([
      { what: 'hostAttribute', text: 'onclick' },
    ]);
  });
});

describe('입력값 채우기', () => {
  const inputs = new Map<string, string | boolean>([
    ['label', '<b>{{wide}}</b>'],
    ['wide', true],
  ]);

  it('바꾼 글자를 다시 해석하지 않는다', () => {
    expect(fill('[{{ label }}] {{none}}', inputs)).toBe('[<b>{{wide}}</b>] ');
  });

  it('닫지 않은 자리에 공백이 길어도 금방 끝난다', () => {
    const text = `{{${' '.repeat(8000)}`;
    expect(filter(element('p', {}, [text])).removed).toEqual([]);
    expect(fill(text, inputs)).toBe(text);
  });

  it('값이 있을 때와 같을 때만 남긴다', () => {
    expect(holds({ input: 'wide' }, inputs)).toBe(true);
    expect(holds({ input: 'none' }, inputs)).toBe(false);
    expect(holds({ input: 'wide', equals: 'true' }, inputs)).toBe(true);
    expect(holds({ input: 'label', equals: '저장' }, inputs)).toBe(false);
    expect(holds(undefined, inputs)).toBe(true);
  });

  it('꺼졌거나 없는 값은 false와 같다고 본다', () => {
    expect(holds({ input: 'none', equals: 'false' }, inputs)).toBe(true);
    expect(holds({ input: 'wide', equals: 'false' }, inputs)).toBe(false);
  });

  it('참·거짓 속성은 넣은 입력값이 참일 때만 붙인다', () => {
    expect(attaches('checked', '{{wide}}', inputs)).toBe(true);
    expect(attaches('checked', '{{none}}', inputs)).toBe(false);
    expect(attaches('disabled', '', inputs)).toBe(true);
    expect(attaches('value', '{{none}}', inputs)).toBe(true);
  });
});
