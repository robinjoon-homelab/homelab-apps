/*
 * 부품을 숨기는 스타일은 끝이 없어 거르기로 다 막을 수 없다. 그려 놓고 실제로 보이는지 센다.
 */

/** 그렸지만 보이지 않는 부품의 ID. [surface]의 왼쪽이나 위로 나간 것은 스크롤해도 볼 수 없다. */
export function unseenParts(parts: ReadonlyMap<string, HTMLElement>, surface: DOMRect): readonly string[] {
  // jsdom에는 배치가 없어 모두 보이는 것으로 둔다.
  if (!('checkVisibility' in HTMLElement.prototype)) return [];
  return [...parts].filter(([, host]) => !isSeen(host, surface)).map(([el]) => el);
}

/** 부품 안의 무엇이든, 또는 자리에 넣은 부품이 하나라도 보이면 보이는 것이다. */
function isSeen(host: HTMLElement, surface: DOMRect): boolean {
  const inner = host.shadowRoot?.querySelectorAll<HTMLElement | SVGElement>('*') ?? [];
  for (const element of inner) if (element.localName !== 'slot' && shows(element, host, surface)) return true;
  return [...host.children].some((child) => child instanceof HTMLElement && isSeen(child, surface));
}

function shows(element: HTMLElement | SVGElement, host: HTMLElement, surface: DOMRect): boolean {
  if (!element.checkVisibility({ opacityProperty: true, visibilityProperty: true })) return false;
  // 아직 받지 못한 그림은 크기가 없다. 숨긴 것이 아니다.
  if (element instanceof HTMLImageElement && !element.complete) return true;
  const own = element.getBoundingClientRect();
  let { left, top, right, bottom } = own;
  for (let around: Element | null = element.parentElement ?? host; around !== null;) {
    if (getComputedStyle(around).overflow !== 'visible') {
      const clip = around.getBoundingClientRect();
      left = Math.max(left, clip.left);
      top = Math.max(top, clip.top);
      right = Math.min(right, clip.right);
      bottom = Math.min(bottom, clip.bottom);
    }
    around = around === host ? null : (around.parentElement ?? host);
  }
  return right > left && bottom > top && right > surface.left && bottom > surface.top;
}
