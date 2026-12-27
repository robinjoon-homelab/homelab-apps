// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { unseenParts } from './unseen';

/** jsdom에는 배치가 없다. 요소에 적은 `box="왼쪽 위 폭 높이"`와 `gone`으로 브라우저의 답을 대신한다. */
beforeEach(() => {
  Object.assign(HTMLElement.prototype, {
    checkVisibility(this: HTMLElement) {
      return (
        this.closest('[gone]') === null && (this.getRootNode() as ShadowRoot).host.closest('[gone]') === null
      );
    },
    getBoundingClientRect(this: HTMLElement) {
      const [x, y, width, height] = (this.getAttribute('box') ?? '0 0 100 20').split(' ').map(Number);
      return new DOMRect(x, y, width, height);
    },
  });
});
afterEach(() => {
  Reflect.deleteProperty(HTMLElement.prototype, 'checkVisibility');
  Reflect.deleteProperty(HTMLElement.prototype, 'getBoundingClientRect');
});

function host(html: string, ...children: readonly HTMLElement[]): HTMLElement {
  const element = document.createElement('flow-part');
  // 시험에서 직접 적은 HTML이다. 에이전트가 쓴 값은 이렇게 넣지 않는다.
  element.attachShadow({ mode: 'open' }).innerHTML = html;
  element.append(...children);
  document.body.append(element);
  return element;
}

const unseen = (parts: Record<string, HTMLElement>) =>
  unseenParts(new Map(Object.entries(parts)), new DOMRect(0, 0, 390, 844));

describe('보이지 않는 부품 세기', () => {
  it('숨겼거나 크기가 없거나 화면의 왼쪽과 위로 나간 부품을 찾는다', () => {
    const gone = host('<p>글</p>');
    gone.setAttribute('gone', '');
    expect(
      unseen({
        shown: host('<p>글</p>'),
        gone,
        inner: host('<div gone><p>글</p></div>'),
        empty: host('<p box="10 10 0 0"></p>'),
        left: host('<p box="-9999 10 100 20">글</p>'),
        below: host('<p box="10 5000 100 20">글</p>'),
      }),
    ).toEqual(['gone', 'inner', 'empty', 'left']);
  });

  it('넘친 것을 자르는 상자 밖의 내용은 보이지 않는 것이다', () => {
    const clipped = '<div box="0 0 100 0" style="overflow: hidden"><p box="0 0 100 20">글</p></div>';
    expect(unseen({ clipped: host(clipped), open: host(clipped.replace('hidden', 'visible')) })).toEqual([
      'clipped',
    ]);
  });

  it('자리에 넣은 부품이 보이면 담은 부품도 보이는 것이다', () => {
    const wrapper = '<slot></slot>';
    expect(unseen({ full: host(wrapper, host('<p>글</p>')), empty: host(wrapper) })).toEqual(['empty']);
  });
});
