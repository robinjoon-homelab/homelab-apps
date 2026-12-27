// @vitest-environment jsdom
import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { ErrorBoundary } from './ErrorBoundary';

function Broken(): never {
  throw new Error('그리다 깨짐');
}

describe('오류 경계', () => {
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it('화면 하나가 깨져도 바깥은 남고, 다른 화면으로 가면 다시 그린다', () => {
    // React가 잡은 오류를 콘솔에 적는다. 시험 결과를 읽기 어렵게 하므로 막는다.
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const page = (place: string, broken: boolean) => (
      <>
        <nav>메뉴</nav>
        <ErrorBoundary place={place}>{broken ? <Broken /> : <p>멀쩡한 화면</p>}</ErrorBoundary>
      </>
    );
    const { rerender } = render(page('/a', true));
    expect(screen.getByText('메뉴')).toBeTruthy();
    expect(screen.getByRole('alert').textContent).toContain('이 화면을 그리지 못했습니다');
    rerender(page('/a', true));
    expect(screen.getByRole('alert')).toBeTruthy();
    rerender(page('/b', false));
    expect(screen.getByText('멀쩡한 화면')).toBeTruthy();
  });
});
