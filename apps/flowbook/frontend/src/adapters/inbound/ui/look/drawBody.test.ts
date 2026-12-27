// @vitest-environment jsdom
import { describe, expect, it } from 'vitest';
import type { FlowElement } from '../../../../domain/flow/flow';
import type { Part, PartInput } from '../../../../domain/kit/kit';
import { fillBrowserGaps } from '../../../../test-support/browser';
import { part } from '../../../../test-support/flows';
import { drawBody } from './drawBody';
import { PreparedKit } from './preparedKit';

fillBrowserGaps();

const input = (name: string, type: PartInput['type'], extra: Partial<PartInput> = {}): PartInput => ({
  name,
  type,
  options: [],
  required: false,
  ...extra,
});

function kitPart(id: string, html: string, css = '', inputs: readonly PartInput[] = []): Part {
  return {
    id,
    name: id,
    role: 'ACTION',
    whenToUse: '',
    whenNotToUse: '',
    states: ['DEFAULT'],
    inputs,
    slots: [],
    look: { html, css },
  };
}

function draw(parts: readonly Part[], ...elements: readonly FlowElement[]) {
  const kit = new PreparedKit({
    tokens: [{ name: 'ink', kind: 'COLOR', value: 'light-dark(#111, #eee)', usage: '' }],
    parts,
  });
  return drawBody(elements, { kit, assetUrl: (id) => `/api/assets/${id}/content`, leads: () => false });
}

const inside = (host: HTMLElement | undefined) => host?.shadowRoot?.innerHTML ?? '';

describe('부품 그리기', () => {
  it('스크립트, 이벤트 속성, 외부 주소를 만들지 않고 걸러냈다고 알린다', () => {
    const { roots } = draw(
      [
        kitPart(
          'evil',
          `<div onclick="steal()" style="position:fixed"><script>steal()</script>
           <img src="https://evil.example/x.png" onerror="steal()"><a href="javascript:steal()">가기</a>
           <iframe srcdoc="<script>steal()</script>"></iframe>남은 글자</div>`,
          'div { background: url(https://evil.example); }',
        ),
      ],
      part('a', 'evil'),
    );
    const html = inside(roots[0]);
    expect(html).toContain('남은 글자');
    expect(html).toContain('일부를 걸러냄');
    const shadow = roots[0]?.shadowRoot;
    expect(shadow?.querySelector('script, iframe, [onclick], [onerror], [style], [href], [src]')).toBeNull();
    const notice = shadow?.querySelector<HTMLElement>('[role=note]');
    expect(notice?.title).toContain('쓸 수 없는 태그: script');
    expect(notice?.title).toContain('쓸 수 없는 스타일 값');
  });

  it('입력값에 든 HTML은 글자로만 보인다', () => {
    const label = '<img src=x onerror=steal()>';
    const { roots } = draw(
      [kitPart('b', '<button aria-label="{{label}}">{{label}}</button>', '', [input('label', 'TEXT')])],
      part('a', 'b', { inputs: { label } }),
    );
    const button = roots[0]?.shadowRoot?.querySelector('button');
    expect(button?.children).toHaveLength(0);
    expect(button?.textContent).toBe(label);
    expect(button?.getAttribute('aria-label')).toBe(label);
    expect(button?.type).toBe('button');
  });

  it('템플릿을 일찍 닫아 거르기를 피하지 못한다', () => {
    const { roots } = draw([kitPart('b', '<p>안</p></template><script>steal()</script>')], part('a', 'b'));
    expect(inside(roots[0])).not.toContain('script');
  });

  it('선택지와 상태는 호스트 속성으로 붙이고, 브라우저가 뜻을 아는 이름은 붙이지 않는다', () => {
    const inputs = [
      input('variant', 'CHOICE', { options: ['plain', 'primary'], default: 'plain' }),
      input('wide', 'FLAG'),
      input('onclick', 'CHOICE', { options: ['steal()'] }),
      input('style', 'CHOICE', { options: ['position:fixed'] }),
    ];
    const { roots } = draw(
      [kitPart('b', '<button>b</button>', '', inputs)],
      part('a', 'b', {
        state: 'BUSY',
        inputs: { wide: true, onclick: 'steal()', style: 'position:fixed' },
      }),
    );
    const attributes = Object.fromEntries(
      [...(roots[0]?.attributes ?? [])].map(({ name, value }) => [name, value]),
    );
    expect(attributes).toEqual({ state: 'busy', variant: 'plain', wide: '' });
    expect(inside(roots[0])).toContain('일부를 걸러냄');
  });

  it('조건에 맞는 요소와 이미지 입력값만 넣는다', () => {
    const html = '<div><img data-when="photo" src="{{photo}}" alt=""><em data-when="tone=loud">!</em></div>';
    const inputs = [input('photo', 'IMAGE'), input('tone', 'CHOICE', { options: ['quiet', 'loud'] })];
    const shown = draw(
      [kitPart('b', html, '', inputs)],
      part('a', 'b', { inputs: { photo: { asset: 'p1' }, tone: 'loud' } }),
      part('c', 'b', { inputs: { tone: 'quiet' } }),
    );
    expect(shown.roots[0]?.shadowRoot?.querySelector('img')?.getAttribute('src')).toBe(
      '/api/assets/p1/content',
    );
    expect(shown.roots[0]?.shadowRoot?.querySelector('em')).not.toBeNull();
    expect(shown.roots[1]?.shadowRoot?.querySelector('img, em')).toBeNull();
  });

  it('맨 위 요소를 차례로 놓고 자식은 자리에 넣고 숨긴 요소는 만들지 않는다', () => {
    const parts = [
      kitPart('page', '<main><slot name="content"></slot></main>'),
      kitPart('text', '<p>글</p>'),
    ];
    const { roots, hosts } = draw(
      parts,
      part('top', 'page', {
        slots: { content: [part('in', 'text'), part('gone', 'text', { hidden: true })] },
      }),
      part('next', 'text'),
    );
    expect(roots).toEqual([hosts.get('top'), hosts.get('next')]);
    expect(hosts.get('in')?.slot).toBe('content');
    expect(hosts.get('in')?.parentElement).toBe(hosts.get('top'));
    expect(hosts.has('gone')).toBe(false);
  });

  it('없는 부품과 그릴 수 없는 모양은 그 자리에 이름을 보여 준다', () => {
    const { roots } = draw([kitPart('two', '<p>1</p><p>2</p>')], part('a', 'unknown'), part('b', 'two'));
    expect(inside(roots[0])).toContain('디자인 시스템에 없는 부품: unknown');
    expect(inside(roots[1])).toContain('그릴 수 없는 부품: two');
  });

  it('예외 조각을 그리고 읽을 수 없는 값은 원문을 보여 준다', () => {
    const { roots } = draw([], {
      type: 'exception',
      el: 'x',
      reason: '',
      tried: [],
      go: [],
      hidden: false,
      pieces: [
        { kind: 'TEXT', content: '<b>글</b>' },
        { kind: 'VECTOR', content: 'M0 0L9 9' },
        { kind: 'SHAPE', content: 'star 9' },
      ],
    });
    const shadow = roots[0]?.shadowRoot;
    expect(shadow?.querySelector('.text')?.textContent).toBe('<b>글</b>');
    expect(shadow?.querySelector('path')?.getAttribute('d')).toBe('M0 0L9 9');
    expect(shadow?.querySelector('.unreadable')?.textContent).toBe('그릴 수 없는 조각: SHAPE star 9');
  });
});
