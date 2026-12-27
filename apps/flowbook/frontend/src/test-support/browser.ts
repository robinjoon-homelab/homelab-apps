import { cleanup } from '@testing-library/react';
import { afterEach, beforeEach } from 'vitest';

/** jsdom에 없는 배치와 스타일시트 기능을 화면이 뜨는 데 필요한 만큼만 채운다. 크기는 모두 0이다. */
export function fillBrowserGaps(width = 1440): void {
  beforeEach(() => {
    window.matchMedia = (query) => {
      const limit = Number(/\d+/.exec(query)?.[0] ?? 0);
      const matches = query.includes('max-width')
        ? width <= limit
        : query.includes('min-width') && width >= limit;
      return Object.assign(new EventTarget(), { matches, media: query }) as MediaQueryList;
    };
    globalThis.ResizeObserver = class {
      observe(): void {}
      unobserve(): void {}
      disconnect(): void {}
    };
    Element.prototype.scrollIntoView = () => undefined;
    Element.prototype.setPointerCapture = () => undefined;
    SVGElement.prototype.getBBox = () => ({ x: 0, y: 0, width: 10, height: 10 }) as DOMRect;
    HTMLDialogElement.prototype.showModal = function showModal(this: HTMLDialogElement) {
      this.open = true;
    };
    HTMLDialogElement.prototype.close = function close(this: HTMLDialogElement) {
      this.open = false;
      this.dispatchEvent(new Event('close'));
    };
  });
  afterEach(() => {
    cleanup();
    window.history.replaceState(null, '', '/');
    window.localStorage.clear();
    window.sessionStorage.clear();
  });
}

declare global {
  interface SVGElement {
    getBBox: () => DOMRect;
  }
}

/** 그려진 부품 호스트. 이전 화면 아래에 깔린 것은 뺀다. */
export function drawnParts(): readonly HTMLElement[] {
  return [...document.querySelectorAll('.device-layer:not([inert]) .body-surface')].flatMap((surface) => [
    ...(surface.shadowRoot?.querySelectorAll<HTMLElement>('flow-part') ?? []),
  ]);
}

/** 시안 안의 버튼. 글자로 찾는다. */
export function mockButton(label: string): HTMLButtonElement {
  const found = drawnParts()
    .map((host) => host.shadowRoot?.querySelector('button'))
    .find((button) => button?.textContent.includes(label) === true);
  if (found === undefined || found === null) throw new Error(`시안에 ${label} 버튼이 없다`);
  return found;
}

/** 시안 위에 그린 표시. `요소 표시` 모양으로 돌려준다. */
export function drawnMarks(): readonly string[] {
  return [...document.querySelectorAll<HTMLElement>('.device-layer:not([inert]) .body-marks > div')].map(
    (box) => `${box.dataset.el} ${box.dataset.mark}`,
  );
}

export function mockText(): string {
  return drawnParts()
    .map((host) => host.shadowRoot?.textContent ?? '')
    .join(' ');
}
