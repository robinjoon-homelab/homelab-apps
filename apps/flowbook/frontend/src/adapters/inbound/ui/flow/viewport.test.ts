import { describe, expect, it } from 'vitest';
import { fitted, panned, showing, zoomed } from './viewport';

const pane = { width: 800, height: 400 };

describe('그래프 보기 범위', () => {
  it('큰 그래프는 줄여서 가운데에 맞추고 작은 그래프는 키우지 않는다', () => {
    expect(fitted(pane, { width: 1600, height: 400 })).toEqual({ scale: 0.5, x: 0, y: 100 });
    expect(fitted(pane, { width: 200, height: 200 })).toEqual({ scale: 1, x: 300, y: 100 });
  });

  it('아무리 큰 그래프도 전체가 들어오고, 거기서 다시 키울 수 있다', () => {
    const view = fitted(pane, { width: 40_000, height: 1000 });
    expect(view).toEqual({ scale: 0.02, x: 0, y: 190 });
    expect(zoomed(view, 0.8, { x: 0, y: 0 }).scale).toBe(0.02);
    expect(zoomed(view, 2, { x: 0, y: 0 }).scale).toBe(0.04);
  });

  it('포인터 아래의 자리를 두고 확대하고, 한도를 넘지 않는다', () => {
    const view = zoomed({ x: 0, y: 0, scale: 1 }, 2, { x: 100, y: 50 });
    expect(view).toEqual({ scale: 2, x: -100, y: -50 });
    expect(zoomed(view, 10, { x: 0, y: 0 }).scale).toBe(2);
    expect(zoomed(view, 0.001, { x: 0, y: 0 }).scale).toBe(0.2);
  });

  it('전체를 맞춘 뒤에는 가장자리의 노드도 옮기지 않는다', () => {
    const graph = { width: 8000, height: 1000 };
    const view = fitted(pane, graph);
    expect(showing(view, pane, { x: 40, y: 400, width: 232, height: 100 })).toBe(view);
    expect(showing(view, pane, { x: graph.width - 272, y: 400, width: 232, height: 100 })).toBe(view);
  });

  it('보이지 않는 노드만 가운데로 옮긴다', () => {
    const view = { x: 0, y: 0, scale: 1 };
    expect(showing(view, pane, { x: 100, y: 100, width: 200, height: 100 })).toBe(view);
    expect(showing(view, pane, { x: 1000, y: 100, width: 200, height: 100 })).toEqual({
      x: -700,
      y: 50,
      scale: 1,
    });
    expect(panned(view, 5, -5)).toEqual({ x: 5, y: -5, scale: 1 });
  });
});
